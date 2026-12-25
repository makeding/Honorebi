@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)

package com.beeregg2001.komorebi.ui.setting

import androidx.compose.ui.platform.LocalContext
import com.beeregg2001.komorebi.R
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.SurfaceDefaults
import androidx.tv.material3.Text
import com.beeregg2001.komorebi.common.safeRequestFocus
import com.beeregg2001.komorebi.data.ConnectionSourcePolicy
import com.beeregg2001.komorebi.ui.components.DialogActionButton
import com.beeregg2001.komorebi.ui.components.DialogActionRole
import com.beeregg2001.komorebi.ui.components.DialogBackdropScrim
import com.beeregg2001.komorebi.ui.components.ThemedDialogSurface
import com.beeregg2001.komorebi.ui.theme.KomorebiTheme
import com.beeregg2001.komorebi.ui.theme.tnum
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun JellyfinConnectionDialog(
    initialUrl: String,
    initialUsername: String,
    isConnected: Boolean,
    onDismiss: () -> Unit,
    onConnect: suspend (url: String, username: String, password: String, apiToken: String) -> Result<Unit>,
    onDisconnect: () -> Unit,
    onQuickStart: suspend (String) -> com.beeregg2001.komorebi.viewmodel.SettingsViewModel.JellyfinQuickConnect,
    onQuickPoll: suspend (com.beeregg2001.komorebi.viewmodel.SettingsViewModel.JellyfinQuickConnect) -> Boolean,
) {
    val context = LocalContext.current
    val colors = KomorebiTheme.colors
    val normalizedUrl = remember(initialUrl) { ConnectionSourcePolicy.normalizeJellyfinUrl(initialUrl) }
    var username by remember { mutableStateOf(initialUsername) }
    var password by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var saving by remember { mutableStateOf(false) }
    var isClosing by remember { mutableStateOf(false) }
    var quickCode by remember { mutableStateOf<String?>(null) }
    var quickJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }

    val scope = rememberCoroutineScope()
    val scrollState = rememberScrollState()
    val usernameFocus = remember { FocusRequester() }
    val quickCancelFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) { delay(150); usernameFocus.safeRequestFocus() }
    LaunchedEffect(quickJob != null) {
        if (quickJob != null) {
            delay(100)
            quickCancelFocus.safeRequestFocus()
        }
    }

    val canSubmit = normalizedUrl.isNotBlank() && username.isNotBlank()
    val hostLabel = remember(initialUrl) {
        ConnectionSourcePolicy.jellyfinHostLabel(initialUrl).ifBlank { initialUrl }
    }
    val connectedSummary = remember(initialUrl, initialUsername) {
        if (initialUsername.isNotBlank() && hostLabel.isNotBlank()) "$initialUsername @ $hostLabel"
        else hostLabel.ifBlank { context.getString(R.string.setting_text_975e90dbbccd) }
    }
    val statusText: String? = error ?: when {
        quickCode != null -> null
        quickJob != null -> context.getString(R.string.setting_text_7e24d4c1ad6b)
        saving -> context.getString(R.string.setting_text_e3d87a18ab2d)
        normalizedUrl.isBlank() -> context.getString(R.string.setting_text_5ba29cec2856)
        isConnected -> context.getString(R.string.setting_jellyfin_connected_to, connectedSummary)
        else -> null
    }
    val isWarningStatus = error != null || normalizedUrl.isBlank()

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(DialogBackdropScrim)
            .focusProperties {
                onExit = { if (!isClosing) cancelFocusChange() }
            }
            .focusGroup()
            .handleSettingBackKey(enabled = !saving) {
                isClosing = true
                onDismiss()
            },
        contentAlignment = Alignment.Center,
    ) {
        ThemedDialogSurface(width = 620.dp) {
            Column(modifier = Modifier.heightIn(max = 540.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        context.getString(R.string.setting_text_f92e5c91ca76),
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                    )
                    if (quickJob == null) {
                        DialogActionButton(
                            role = DialogActionRole.Secondary,
                            enabled = normalizedUrl.isNotBlank() && !saving,
                            onClick = {
                                error = null
                                quickJob = scope.launch {
                                    try {
                                        val session = onQuickStart(normalizedUrl)
                                        quickCode = session.code
                                        val connected = kotlinx.coroutines.withTimeoutOrNull(600_000) {
                                            while (true) {
                                                delay(5000)
                                                if (onQuickPoll(session)) break
                                            }
                                            true
                                        } ?: false
                                        if (connected) { isClosing = true; onDismiss() }
                                        else error = context.getString(R.string.setting_text_17ccb5de9ba6)
                                    } catch (cancelled: CancellationException) {
                                        throw cancelled
                                    } catch (failure: Exception) {
                                        error = failure.message ?: context.getString(R.string.setting_text_ecfe31c2fae0)
                                    } finally { quickCode = null; quickJob = null }
                                }
                            },
                        ) {
                            Text(context.getString(R.string.setting_text_3344ddaead10))
                        }
                    }
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    context.getString(R.string.setting_jellyfin_server_url, normalizedUrl.ifBlank { initialUrl }),
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.textSecondary,
                )
                Spacer(Modifier.height(12.dp))

                if (quickJob != null) {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        colors = SurfaceDefaults.colors(containerColor = colors.surfaceElevated),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("jellyfin-status"),
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 24.dp, vertical = 28.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(14.dp),
                        ) {
                            if (quickCode != null) {
                                Text(
                                    text = quickCode!!.chunked(3).joinToString(" "),
                                    style = MaterialTheme.typography.displayLarge.tnum,
                                    fontSize = 64.sp,
                                    lineHeight = 72.sp,
                                    fontWeight = FontWeight.Bold,
                                    letterSpacing = 10.sp,
                                    color = colors.accent,
                                    textAlign = TextAlign.Center,
                                )
                                Text(
                                    text = context.getString(R.string.setting_jellyfin_quick_code, quickCode),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = colors.textSecondary,
                                    textAlign = TextAlign.Center,
                                )
                            } else {
                                androidx.compose.material3.CircularProgressIndicator(
                                    modifier = Modifier.size(40.dp),
                                )
                                Text(
                                    text = context.getString(R.string.setting_text_7e24d4c1ad6b),
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = colors.textSecondary,
                                    textAlign = TextAlign.Center,
                                )
                            }
                        }
                    }
                } else {
                    Column(
                        modifier = Modifier
                            .weight(1f, fill = false)
                            .verticalScroll(scrollState),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                context.getString(R.string.setting_text_7d25d9bcaa8b),
                                style = MaterialTheme.typography.labelMedium,
                                color = colors.textSecondary,
                            )
                            DialogTextField(
                                value = username,
                                onValueChange = { if (!saving) { username = it; error = null } },
                                placeholder = context.getString(R.string.setting_text_7d25d9bcaa8b),
                                focusRequester = usernameFocus,
                            )
                        }
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                context.getString(R.string.setting_text_a9694dc2e83b),
                                style = MaterialTheme.typography.labelMedium,
                                color = colors.textSecondary,
                            )
                            DialogTextField(
                                value = password,
                                onValueChange = { if (!saving) { password = it; error = null } },
                                placeholder = context.getString(R.string.setting_text_e2d5ec499eca),
                                isPassword = true,
                            )
                        }
                    }

                    if (statusText != null) {
                        Spacer(Modifier.height(10.dp))
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 24.dp)
                                .testTag("jellyfin-status"),
                            contentAlignment = Alignment.CenterStart,
                        ) {
                            Text(
                                text = statusText,
                                color = if (isWarningStatus) colors.danger else colors.textSecondary,
                                style = MaterialTheme.typography.bodyMedium,
                            )
                        }
                    }
                }

                Spacer(Modifier.height(16.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    if (quickJob != null) {
                        DialogActionButton(
                            role = DialogActionRole.Secondary,
                            onClick = {
                                quickJob?.cancel()
                                quickJob = null
                                quickCode = null
                                scope.launch { delay(100); usernameFocus.safeRequestFocus() }
                            },
                            modifier = Modifier.weight(1f).focusRequester(quickCancelFocus),
                        ) { Text(context.getString(R.string.setting_text_e2cd1711cd80)) }

                        DialogActionButton(
                            role = DialogActionRole.Secondary,
                            onClick = {
                                quickJob?.cancel()
                                quickJob = null
                                quickCode = null
                                isClosing = true
                                onDismiss()
                            },
                            modifier = Modifier.weight(1f),
                        ) { Text(stringResource(R.string.setting_text_269b0f92e460)) }
                    } else {
                        DialogActionButton(
                            role = DialogActionRole.Secondary,
                            onClick = { isClosing = true; onDismiss() },
                            modifier = Modifier.weight(1f),
                            enabled = !saving,
                        ) { Text(stringResource(R.string.setting_text_269b0f92e460)) }

                        if (isConnected) {
                            DialogActionButton(
                                role = DialogActionRole.Destructive,
                                onClick = {
                                    isClosing = true
                                    onDisconnect()
                                    onDismiss()
                                },
                                modifier = Modifier.weight(1f).testTag("jellyfin-disconnect"),
                                enabled = !saving,
                            ) { Text(stringResource(R.string.setting_text_092575584aa9)) }
                        }

                        DialogActionButton(
                            role = DialogActionRole.Primary,
                            onClick = {
                                if (!canSubmit) return@DialogActionButton
                                saving = true
                                error = null
                                scope.launch {
                                    try {
                                        onConnect(normalizedUrl, username, password, "")
                                            .onSuccess {
                                                isClosing = true
                                                onDismiss()
                                            }
                                            .onFailure { err ->
                                                error = err.message ?: context.getString(R.string.setting_text_7d6a75d6eb53)
                                            }
                                    } catch (cancelled: CancellationException) {
                                        throw cancelled
                                    } catch (_: Exception) {
                                        error = context.getString(R.string.setting_text_7d6a75d6eb53)
                                    } finally {
                                        saving = false
                                    }
                                }
                            },
                            modifier = Modifier.weight(1f).testTag("jellyfin-connect"),
                            enabled = !saving && canSubmit,
                        ) { Text(if (saving) context.getString(R.string.setting_text_281e2ad74aa2) else context.getString(R.string.setting_text_af988131e745)) }
                    }
                }
            }
        }
    }
}
