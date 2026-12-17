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
) {
    val colors = KomorebiTheme.colors
    var url by remember { mutableStateOf(initialUrl) }
    var username by remember { mutableStateOf(initialUsername) }
    var password by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var saving by remember { mutableStateOf(false) }
    var isClosing by remember { mutableStateOf(false) }

    val scope = rememberCoroutineScope()
    val scrollState = rememberScrollState()
    val urlFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) { delay(150); urlFocus.safeRequestFocus() }

    val normalizedPreview = ConnectionSourcePolicy.normalizeJellyfinUrl(url)
    val canSubmit = normalizedPreview.isNotBlank() && username.isNotBlank()
    val connectedSummary = remember(initialUrl, initialUsername) {
        val host = ConnectionSourcePolicy.jellyfinHostLabel(initialUrl)
        if (initialUsername.isNotBlank() && host.isNotBlank()) "$initialUsername @ $host"
        else host.ifBlank { "接続済み" }
    }
    val statusText = error ?: when {
        saving -> "Jellyfin サーバーへ接続確認中…"
        url.isNotBlank() && normalizedPreview.isBlank() -> "URL の形式が正しくありません（例: http://192.168.1.10:8096）。"
        isConnected -> "現在の接続先: $connectedSummary"
        else -> "サーバー URL とユーザー名・パスワードを入力してください。"
    }
    val isWarningStatus = error != null || (url.isNotBlank() && normalizedPreview.isBlank())

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(DialogBackdropScrim)
            .focusProperties {
                exit = { if (isClosing) FocusRequester.Default else FocusRequester.Cancel }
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
                    "Jellyfin サーバー接続",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    "HonomiTV/EDCB/Mirakurun と併用できる追加ソースとして Jellyfin を接続します。「スマホで設定」からも設定できます。",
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
                            "サーバー URL (必須)",
                            style = MaterialTheme.typography.labelMedium,
                            color = colors.textSecondary,
                        )
                        DialogTextField(
                            value = url,
                            onValueChange = { if (!saving) { url = it; error = null } },
                            placeholder = "例: http://192.168.1.10:8096",
                            focusRequester = urlFocus,
                        )
                    }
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
                            placeholder = "パスワード",
                            isPassword = true,
                        )
                    }
                }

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
                                    onConnect(url, username, password, "")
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
                        enabled = !saving && canSubmit,
                    ) { Text(if (saving) "接続中…" else "接続して保存") }
                }
            }
        }
    }
}
