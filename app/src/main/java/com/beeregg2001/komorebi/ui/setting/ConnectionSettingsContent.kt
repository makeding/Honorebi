@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)

package com.beeregg2001.komorebi.ui.setting

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.beeregg2001.komorebi.common.AppStrings
import com.beeregg2001.komorebi.common.safeRequestFocus
import com.beeregg2001.komorebi.data.ConnectionSource
import com.beeregg2001.komorebi.data.ConnectionSourcePolicy
import com.beeregg2001.komorebi.ui.theme.KomorebiTheme
import com.beeregg2001.komorebi.viewmodel.SmbServer

@Composable
fun ConnectionSettingsContent(
    prefs: SettingPreferences,
    honomiUserName: String?,
    onHonomiAccountClick: () -> Unit,
    onAddSmbServer: () -> Unit,
    onSmbServerClick: (SmbServer) -> Unit,
    smbItemRs: List<FocusRequester>,
    onSelectEdcbPlayMethod: () -> Unit,
    onEdit: (String, String) -> Unit,
    onWebSetup: (ConnectionSource?) -> Unit,
    onSelectBackend: (List<ConnectionSource>) -> Unit,
    onRefreshTif: () -> Unit,
    onSelectSrc: () -> Unit,
    onEditCloudflareAccess: () -> Unit,
    itemRs: List<FocusRequester>,
    sidebarR: FocusRequester,
    scrollState: ScrollState,
    isDialogOpen: Boolean,
    onClick: (FocusRequester) -> Unit,
    tifIntegrationEnabled: Boolean = true,
    onEditJellyfin: () -> Unit = {},
    onWebSetupJellyfin: () -> Unit = { onWebSetup(null) },
    onLogoutJellyfin: () -> Unit = {},
    onSearchServers: (Boolean) -> Unit = {},
    onToggleTrustLocalSelfSignedCerts: (Boolean) -> Unit = {},
) {
    var source by remember { mutableStateOf<ConnectionSource?>(null) }
    var jellyfinDetail by remember { mutableStateOf(false) }
    var origin by remember { mutableIntStateOf(0) }
    var navigating by remember { mutableStateOf(false) }
    val configured = ConnectionSourcePolicy.configured(
        prefs.konomiIp, prefs.konomiPort, prefs.edcbIp, prefs.edcbPort,
        prefs.mirakurunIp, prefs.mirakurunPort,
    )
    val selectable = configured + listOfNotNull(
        ConnectionSource.TIF.takeIf { tifIntegrationEnabled || prefs.backendType == ConnectionSource.TIF.backend }
    )
    val canSelectMain = true
    val colors = KomorebiTheme.colors
    val tifFirst = remember { FocusRequester() }
    val tifLast = remember { FocusRequester() }
    val discoveryFocus = remember { FocusRequester() }

    fun returnToSources() { source = null; jellyfinDetail = false; navigating = true }
    LaunchedEffect(source, jellyfinDetail) {
        if (navigating) {
            scrollState.scrollTo(0)
            withFrameNanos { }
            // Root and detail lists share requesters so sidebar entry always remains attached.
            val isRoot = source == null && !jellyfinDetail
            itemRs[if (isRoot) origin else 1].safeRequestFocus("ConnectionSource_Navigate")
            navigating = false
        }
    }

    @Composable
    fun row(index: Int, title: String, value: String, icon: ImageVector,
            up: FocusRequester, down: FocusRequester, enabled: Boolean = true, action: () -> Unit) {
        SettingItem(title, value, icon, enabled = enabled,
            modifier = Modifier.focusRequester(itemRs[index]).focusProperties {
                left = sidebarR; this.up = up; this.down = down
            }, onClick = { onClick(itemRs[index]); action() })
    }

    Column(
        modifier = Modifier.handleSettingBackKey(enabled = (source != null || jellyfinDetail) && !isDialogOpen) {
            returnToSources()
        },
        verticalArrangement = Arrangement.spacedBy(24.dp),
    ) {
        Text(
            when {
                source != null -> "${source!!.label} 設定"
                jellyfinDetail -> "Jellyfin 設定"
                else -> AppStrings.SETTINGS_CATEGORY_CONNECTION
            },
            style = MaterialTheme.typography.headlineMedium, color = colors.textPrimary,
            fontWeight = FontWeight.Bold)
        val detail = source
        if (jellyfinDetail) {
            row(0, "接続設定に戻る", "", Icons.AutoMirrored.Filled.ArrowBack,
                FocusRequester.Cancel, itemRs[1]) { returnToSources() }
            row(1, "スマホで設定", "", Icons.Default.QrCode,
                itemRs[0], discoveryFocus) { onWebSetupJellyfin() }
            SettingsSection("接続先") {
                SettingItem("サーバーを検索", "", Icons.Default.Search,
                    modifier = Modifier.focusRequester(discoveryFocus).focusProperties {
                        left = sidebarR; up = itemRs[1]; down = itemRs[2]
                    }, onClick = { onClick(discoveryFocus); onSearchServers(true) })
                row(2, "サーバー URL", prefs.jellyfinUrl.ifBlank { AppStrings.SETTINGS_VALUE_UNSET }, Icons.Default.Link,
                    discoveryFocus, itemRs[3]) { onEdit("Jellyfin (サーバー URL)", prefs.jellyfinUrl) }
            }
            SettingsSection("Jellyfin アカウント") {
                val jellyfinConnected = prefs.jellyfinEnabled &&
                    prefs.jellyfinUrl.isNotBlank() &&
                    prefs.jellyfinAccessToken.isNotBlank()
                if (jellyfinConnected) {
                    row(3, "ログアウト", prefs.jellyfinUsername.ifBlank { "接続済み" }, Icons.Default.AccountCircle,
                        itemRs[2], FocusRequester.Cancel, action = onLogoutJellyfin)
                } else {
                    val loginSubtitle = if (prefs.jellyfinUrl.isBlank()) {
                        "先にサーバー URL を設定してください"
                    } else {
                        "ユーザー名とパスワードでログイン"
                    }
                    row(3, "ログイン", loginSubtitle, Icons.Default.AccountCircle,
                        itemRs[2], FocusRequester.Cancel, action = onEditJellyfin)
                }
            }
        } else if (detail != null) {
            row(0, "接続設定に戻る", "", Icons.AutoMirrored.Filled.ArrowBack,
                FocusRequester.Cancel, itemRs[1]) { returnToSources() }
            row(1, "スマホで設定", "", Icons.Default.QrCode,
                itemRs[0], if (detail == ConnectionSource.KONOMITV) discoveryFocus else itemRs[2]) { onWebSetup(detail) }
            SettingsSection("接続先") {
                if (detail == ConnectionSource.KONOMITV) {
                    SettingItem("サーバーを検索", "", Icons.Default.Search,
                        modifier = Modifier.focusRequester(discoveryFocus).focusProperties {
                            left = sidebarR; up = itemRs[1]; down = itemRs[2]
                        }, onClick = { onClick(discoveryFocus); onSearchServers(false) })
                }
                val host = when (detail) {
                    ConnectionSource.KONOMITV -> prefs.konomiIp.takeUnless { it == ConnectionSourcePolicy.KONOMI_PLACEHOLDER }.orEmpty()
                    ConnectionSource.EDCB -> prefs.edcbIp
                    ConnectionSource.MIRAKURUN -> prefs.mirakurunIp
                    ConnectionSource.TIF -> error("TV input has no network address")
                }
                val port = when (detail) {
                    ConnectionSource.KONOMITV -> prefs.konomiPort
                    ConnectionSource.EDCB -> prefs.edcbPort
                    ConnectionSource.MIRAKURUN -> prefs.mirakurunPort
                    ConnectionSource.TIF -> error("TV input has no network port")
                }
                row(2, "IPアドレス", host.ifBlank { AppStrings.SETTINGS_VALUE_UNSET }, Icons.Default.Link,
                    if (detail == ConnectionSource.KONOMITV) discoveryFocus else itemRs[1], itemRs[3]) { onEdit("${detail.label} (IPアドレス)", host) }
                val portTitle = if (detail == ConnectionSource.EDCB) "TCPポート" else "ポート"
                row(3, portTitle, port, Icons.Default.Numbers, itemRs[2],
                    if (detail == ConnectionSource.MIRAKURUN) FocusRequester.Cancel else itemRs[4]) {
                    onEdit("${detail.label} ($portTitle)", port)
                }
                if (detail == ConnectionSource.EDCB) {
                    row(4, "HTTP/HTTPSポート", prefs.edcbHttpPort, Icons.Default.Numbers,
                        itemRs[3], itemRs[5]) { onEdit("EDCB (HTTP/HTTPSポート)", prefs.edcbHttpPort) }
                }
            }
            if (detail == ConnectionSource.KONOMITV) {
                SettingsSection("HonomiTV アカウント") {
                    row(4, if (honomiUserName == null) "ログイン" else "ログアウト",
                        honomiUserName ?: "再生履歴を同期", Icons.Default.AccountCircle,
                        itemRs[3], FocusRequester.Cancel, action = onHonomiAccountClick)
                }
            }
            if (detail == ConnectionSource.EDCB) {
                SettingsSection("録画再生") {
                    row(5, "録画ファイルの再生方式",
                        if (prefs.edcbRecordPlayMethod == "DIRECT") "直接アクセス (高速シーク可)" else "API経由 (api/xcode)",
                        Icons.Default.PlayCircleOutline, itemRs[4], FocusRequester.Cancel,
                        action = onSelectEdcbPlayMethod)
                }
            }
        } else {
            row(0, "スマホで設定", "", Icons.Default.QrCode, FocusRequester.Cancel, itemRs[1]) { onWebSetup(null) }
            SettingsSection("接続先") {
                ConnectionSource.entries.filter { it != ConnectionSource.TIF }.forEachIndexed { index, entry ->
                    row(index + 1, entry.label, if (entry in configured) "設定済み" else AppStrings.SETTINGS_VALUE_UNSET,
                        when (entry) {
                            ConnectionSource.KONOMITV -> ImageVector.vectorResource(com.beeregg2001.komorebi.R.drawable.ic_konomitv_logo)
                            ConnectionSource.MIRAKURUN -> ImageVector.vectorResource(com.beeregg2001.komorebi.R.drawable.ic_mirakurun_logo)
                            ConnectionSource.EDCB, ConnectionSource.TIF -> Icons.Default.Dns
                        },
                        itemRs[index],
                        itemRs[index + 2]) {
                        origin = index + 1; source = entry; navigating = true
                    }
                }
                val jellyfinConnected = prefs.jellyfinEnabled &&
                    prefs.jellyfinUrl.isNotBlank() &&
                    prefs.jellyfinAccessToken.isNotBlank()
                val jellyfinStatus = when {
                    jellyfinConnected -> {
                        val host = ConnectionSourcePolicy.jellyfinHostLabel(prefs.jellyfinUrl)
                        if (prefs.jellyfinUsername.isNotBlank() && host.isNotBlank()) {
                            "${prefs.jellyfinUsername} @ $host"
                        } else {
                            "接続済み"
                        }
                    }
                    prefs.jellyfinUrl.isNotBlank() -> "未ログイン"
                    else -> AppStrings.SETTINGS_VALUE_UNSET
                }
                row(4, "Jellyfin", jellyfinStatus,
                    ImageVector.vectorResource(com.beeregg2001.komorebi.R.drawable.ic_jellyfin_logo), itemRs[3], itemRs[5]) {
                    origin = 4; jellyfinDetail = true; navigating = true
                }
            }
            val selected = ConnectionSourcePolicy.resolve(prefs.backendType, selectable)
            SettingsSection("メインシステム") {
                row(5, "メインシステム",
                    selectable.firstOrNull { it.backend == selected }?.label ?: AppStrings.SETTINGS_VALUE_UNSET,
                    Icons.Default.CheckCircle, itemRs[4],
                    if (selected == ConnectionSource.TIF.backend) tifFirst else itemRs[6], enabled = canSelectMain) {
                    onSelectBackend(selectable)
                }
                if (selected == ConnectionSource.TIF.backend) {
                    TifInputSettings(onRefresh = onRefreshTif, first = tifFirst, last = tifLast,
                        before = itemRs[5], after = itemRs[6], sidebar = sidebarR)
                }
            }
            SettingsSection("ライブ視聴") {
                row(6, "優先ソース", when (prefs.preferredSource) {
                    "MIRAKURUN" -> "Mirakurun を優先"
                    "EDCB" -> "EDCB (ダイレクトストリーミング)"
                    else -> "メインシステムに従う（トランスコード）"
                }, Icons.Default.PriorityHigh,
                    if (selected == ConnectionSource.TIF.backend) tifLast else itemRs[5],
                    itemRs[7],
                    action = onSelectSrc)
            }
            SettingsSection("ヘッダープロファイル") {
                row(7, "スマホで設定",
                    "",
                    Icons.Default.QrCode, itemRs[6], itemRs[8], action = onEditCloudflareAccess)
            }
            SettingsSection("セキュリティ") {
                row(
                    8,
                    "ローカルの自己署名証明書を信頼",
                    if (prefs.trustLocalSelfSignedCerts) "ON" else "OFF",
                    Icons.Default.Security,
                    itemRs[7],
                    itemRs[9],
                ) {
                    onToggleTrustLocalSelfSignedCerts(!prefs.trustLocalSelfSignedCerts)
                }
            }
            SettingsSection("ファイルライブラリ (SMB) 接続設定") {
                row(9, "新しいSMBサーバーを追加", "", Icons.Default.Add,
                    itemRs[8], smbItemRs.firstOrNull() ?: FocusRequester.Cancel, action = onAddSmbServer)
                if (prefs.smbServerList.isEmpty()) {
                    Text("登録されたSMBサーバーはありません", modifier = Modifier.padding(16.dp),
                        style = MaterialTheme.typography.bodyMedium, color = colors.textSecondary.copy(0.6f))
                }
                prefs.smbServerList.forEachIndexed { index, server ->
                    val requester = smbItemRs[index]
                    SettingItem(server.name, server.ip, Icons.Default.Storage,
                        modifier = Modifier.focusRequester(requester).focusProperties {
                            left = sidebarR
                            up = if (index == 0) itemRs[9] else smbItemRs[index - 1]
                            down = smbItemRs.getOrNull(index + 1) ?: FocusRequester.Cancel
                        }, onClick = { onClick(requester); onSmbServerClick(server) })
                }
            }
        }
    }
}
