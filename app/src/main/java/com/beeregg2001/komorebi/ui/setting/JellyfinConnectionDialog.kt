@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)

package com.beeregg2001.komorebi.ui.setting

import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.beeregg2001.komorebi.common.safeRequestFocus
import com.beeregg2001.komorebi.data.ConnectionSourcePolicy
import com.beeregg2001.komorebi.ui.components.DialogActionButton
import com.beeregg2001.komorebi.ui.components.DialogActionRole
import com.beeregg2001.komorebi.ui.components.DialogBackdropScrim
import com.beeregg2001.komorebi.ui.components.ThemedDialogSurface
import com.beeregg2001.komorebi.ui.theme.KomorebiTheme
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
    LaunchedEffect(Unit) { delay(150); usernameFocus.safeRequestFocus() }

    val canSubmit = normalizedUrl.isNotBlank() && username.isNotBlank()
    val hostLabel = remember(initialUrl) {
        ConnectionSourcePolicy.jellyfinHostLabel(initialUrl).ifBlank { initialUrl }
    }
    val connectedSummary = remember(initialUrl, initialUsername) {
        if (initialUsername.isNotBlank() && hostLabel.isNotBlank()) "$initialUsername @ $hostLabel"
        else hostLabel.ifBlank { "接続済み" }
    }
    val statusText = error ?: when {
        quickCode != null -> "ログイン済みの Jellyfin で Quick Connect を開き、コード $quickCode を入力してください。"
        quickJob != null -> "Quick Connect を開始しています…"
        saving -> "Jellyfin サーバーへ接続確認中…"
        normalizedUrl.isBlank() -> "サーバー URL が未設定または不正です。前の画面でサーバー URL を設定してください。"
        isConnected -> "現在の接続先: $connectedSummary"
        else -> "ユーザー名とパスワードを入力してください（パスワード未設定の場合は空欄可）。"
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
                Text(
                    "Jellyfin ログイン",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    "サーバー URL: ${normalizedUrl.ifBlank { initialUrl }}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.textSecondary,
                )
                Spacer(Modifier.height(10.dp))

                Column(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .verticalScroll(scrollState),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            "ユーザー名",
                            style = MaterialTheme.typography.labelMedium,
                            color = colors.textSecondary,
                        )
                        DialogTextField(
                            value = username,
                            onValueChange = { if (!saving) { username = it; error = null } },
                            placeholder = "ユーザー名",
                            focusRequester = usernameFocus,
                        )
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            "パスワード",
                            style = MaterialTheme.typography.labelMedium,
                            color = colors.textSecondary,
                        )
                        DialogTextField(
                            value = password,
                            onValueChange = { if (!saving) { password = it; error = null } },
                            placeholder = "パスワード（未設定の場合は空欄可）",
                            isPassword = true,
                        )
                    }
                }

                Spacer(Modifier.height(8.dp))

                DialogActionButton(
                    role = DialogActionRole.Secondary,
                    enabled = normalizedUrl.isNotBlank() && !saving,
                    onClick = {
                        if (quickJob != null) {
                            quickJob?.cancel(); quickJob = null; quickCode = null
                        } else {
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
                                    else error = "認証がタイムアウトしました。もう一度お試しください。"
                                } catch (cancelled: CancellationException) {
                                    throw cancelled
                                } catch (failure: Exception) {
                                    error = failure.message ?: "Quick Connect に失敗しました。もう一度お試しください。"
                                } finally { quickCode = null; quickJob = null }
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text(if (quickJob != null) "Quick Connect をキャンセル" else "Quick Connect でログイン") }

                Spacer(Modifier.height(8.dp))

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 36.dp)
                        .testTag("jellyfin-status"),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    Text(
                        text = statusText,
                        color = if (isWarningStatus) colors.danger else colors.textSecondary,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }

                Spacer(Modifier.height(8.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    DialogActionButton(
                        role = DialogActionRole.Secondary,
                        onClick = { isClosing = true; onDismiss() },
                        modifier = Modifier.weight(1f),
                        enabled = !saving,
                    ) { Text("キャンセル") }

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
                        ) { Text("切断") }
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
                                            error = err.message ?: "Jellyfin への接続に失敗しました。"
                                        }
                                } catch (cancelled: CancellationException) {
                                    throw cancelled
                                } catch (_: Exception) {
                                    error = "Jellyfin への接続に失敗しました。"
                                } finally {
                                    saving = false
                                }
                            }
                        },
                        modifier = Modifier.weight(1f).testTag("jellyfin-connect"),
                        enabled = !saving && quickJob == null && canSubmit,
                    ) { Text(if (saving) "ログイン中…" else "接続してログイン") }
                }
            }
        }
    }
}
