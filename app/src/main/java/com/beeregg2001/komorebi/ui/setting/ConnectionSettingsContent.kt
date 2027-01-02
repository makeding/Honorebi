@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)

package com.beeregg2001.komorebi.ui.setting

import moe.huggy.honorebi.ui.setting.ConnectionField
import androidx.compose.ui.platform.LocalContext
import com.beeregg2001.komorebi.R
import androidx.compose.ui.res.stringResource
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
import com.beeregg2001.komorebi.common.safeRequestFocus
import com.beeregg2001.komorebi.data.ConnectionSource
import com.beeregg2001.komorebi.data.ConnectionSourcePolicy
import com.beeregg2001.komorebi.data.network.HeaderProfile
import com.beeregg2001.komorebi.ui.theme.KomorebiTheme
import com.beeregg2001.komorebi.data.smb.SmbServer

@Composable
fun ConnectionSettingsContent(
    prefs: SettingPreferences,
    honomiUserName: String?,
    onHonomiAccountClick: () -> Unit,
    onHonoLink: () -> Unit,
    honoLinkAvailable: Boolean,
    honoLinkStatus: String = "",
    onAddSmbServer: () -> Unit,
    onSmbServerClick: (SmbServer) -> Unit,
    smbItemRs: List<FocusRequester>,
    onSelectEdcbPlayMethod: () -> Unit,
    onEdit: (ConnectionField, String) -> Unit,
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
    onJellyfinHonoLink: () -> Unit = {},
    onWebSetupJellyfin: () -> Unit = { onWebSetup(null) },
    onLogoutJellyfin: () -> Unit = {},
    onSearchServers: (Boolean) -> Unit = {},
    onToggleTrustLocalSelfSignedCerts: (Boolean) -> Unit = {},
    hasMultipleProfiles: Boolean = false,
    isOwnerOrElevated: Boolean = true,
    honomiUseSharedServer: Boolean = true,
    honomiCustomHeaderProfileId: String? = null,
    jellyfinUseSharedServer: Boolean = true,
    jellyfinCustomHeaderProfileId: String? = null,
    availableHeaderProfiles: List<HeaderProfile> = emptyList(),
    onSelectHonomiConnectionMode: () -> Unit = {},
    onSelectHonomiCustomHeaderProfile: () -> Unit = {},
    onSelectJellyfinConnectionMode: () -> Unit = {},
    onSelectJellyfinCustomHeaderProfile: () -> Unit = {},
    onRequireOwnerGuard: (action: () -> Unit) -> Unit = { it() },
) {
    val context = LocalContext.current
    var source by remember { mutableStateOf<ConnectionSource?>(null) }
    var jellyfinDetail by remember { mutableStateOf(false) }
    var origin by remember { mutableIntStateOf(0) }
    var navigating by remember { mutableStateOf(false) }
    val configured = ConnectionSourcePolicy.configured(
        prefs.konomiIp, prefs.konomiPort, prefs.edcbIp, prefs.edcbPort,
        prefs.epgStationIp, prefs.epgStationPort, prefs.mirakurunIp, prefs.mirakurunPort,
    )
    val selectable = configured + listOfNotNull(
        ConnectionSource.TIF.takeIf { tifIntegrationEnabled || prefs.backendType == ConnectionSource.TIF.backend }
    )
    val canSelectMain = true
    val colors = KomorebiTheme.colors
    val tifFirst = remember { FocusRequester() }
    val tifLast = remember { FocusRequester() }
    val discoveryFocus = remember { FocusRequester() }
    val modeFocus = remember { FocusRequester() }
    val headerFocus = remember { FocusRequester() }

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
                source != null -> context.getString(R.string.setting_text_5579e5bd41bb , source!!.label)
                jellyfinDetail -> context.getString(R.string.setting_text_d292aa21d26b)
                else -> context.getString(R.string.appstrings_settings_category_connection)
            },
            style = MaterialTheme.typography.headlineMedium, color = colors.textPrimary,
            fontWeight = FontWeight.Bold)
        val detail = source
        if (jellyfinDetail) {
            val showJellyfinConnectionMode = hasMultipleProfiles || !jellyfinUseSharedServer
            row(0, context.getString(R.string.setting_text_ceb84a0388bd), "", Icons.AutoMirrored.Filled.ArrowBack,
                FocusRequester.Cancel, itemRs[1]) { returnToSources() }
            row(1, context.getString(R.string.setting_text_8b8e9508a75e), "", Icons.Default.QrCode,
                itemRs[0], if (showJellyfinConnectionMode) modeFocus else discoveryFocus) {
                if (jellyfinUseSharedServer) onRequireOwnerGuard(onWebSetupJellyfin) else onWebSetupJellyfin()
            }
            if (showJellyfinConnectionMode) {
                SettingsSection(context.getString(R.string.profile_backend_connection_mode)) {
                    SettingItem(
                        title = context.getString(R.string.profile_backend_connection_mode),
                        value = context.getString(
                            if (jellyfinUseSharedServer) R.string.profile_backend_use_shared
                            else R.string.profile_backend_use_dedicated,
                        ),
                        icon = Icons.Default.Dns,
                        modifier = Modifier.focusRequester(modeFocus).focusProperties {
                            left = sidebarR; up = itemRs[1]; down = discoveryFocus
                        },
                        onClick = { onClick(modeFocus); onSelectJellyfinConnectionMode() },
                    )
                }
            }
            SettingsSection(context.getString(R.string.setting_text_e9f5741c1c36)) {
                SettingItem(context.getString(R.string.setting_text_ce86cb5673ac), "", Icons.Default.Search,
                    modifier = Modifier.focusRequester(discoveryFocus).focusProperties {
                        left = sidebarR
                        up = if (showJellyfinConnectionMode) modeFocus else itemRs[1]
                        down = itemRs[2]
                    }, onClick = {
                        onClick(discoveryFocus)
                        if (jellyfinUseSharedServer) onRequireOwnerGuard { onSearchServers(true) }
                        else onSearchServers(true)
                    })
                row(2, context.getString(R.string.setting_text_9b5458c5d63d), prefs.jellyfinUrl.ifBlank { context.getString(R.string.appstrings_settings_value_unset) }, Icons.Default.Link,
                    discoveryFocus, if (!jellyfinUseSharedServer) headerFocus else itemRs[3]) {
                    if (jellyfinUseSharedServer) {
                        onRequireOwnerGuard { onEdit(ConnectionField.JELLYFIN_URL, prefs.jellyfinUrl) }
                    } else {
                        onEdit(ConnectionField.JELLYFIN_URL, prefs.jellyfinUrl)
                    }
                }
                if (!jellyfinUseSharedServer) {
                    val headerName = availableHeaderProfiles
                        .firstOrNull { it.id == jellyfinCustomHeaderProfileId }
                        ?.name
                        ?: context.getString(R.string.profile_backend_header_none)
                    SettingItem(
                        title = context.getString(R.string.profile_backend_header_profile),
                        value = headerName,
                        icon = Icons.Default.Security,
                        modifier = Modifier.focusRequester(headerFocus).focusProperties {
                            left = sidebarR; up = itemRs[2]; down = itemRs[3]
                        },
                        onClick = { onClick(headerFocus); onSelectJellyfinCustomHeaderProfile() },
                    )
                } else if (!isOwnerOrElevated) {
                    Text(
                        text = context.getString(R.string.profile_backend_shared_edit_owner_only),
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textMuted,
                        modifier = Modifier.padding(horizontal = 8.dp),
                    )
                }
            }
            SettingsSection(context.getString(R.string.setting_text_ae3ae477dde2)) {
                val jellyfinConnected = prefs.jellyfinEnabled &&
                    prefs.jellyfinUrl.isNotBlank() &&
                    prefs.jellyfinAccessToken.isNotBlank()
                val accountUp = if (!jellyfinUseSharedServer) headerFocus else itemRs[2]
                val showLink = honoLinkAvailable && (!jellyfinConnected || prefs.jellyfinUrl.endsWith(".jellyfin.honolink.invalid:8096"))
                val next = if (showLink) itemRs[4] else FocusRequester.Cancel
                if (jellyfinConnected) {
                    row(3, context.getString(R.string.setting_text_33dedd9357ad), prefs.jellyfinUsername.ifBlank { context.getString(R.string.setting_text_975e90dbbccd) }, Icons.Default.AccountCircle,
                        accountUp, next, action = onLogoutJellyfin)
                } else {
                    val loginSubtitle = if (prefs.jellyfinUsername.isNotBlank() && prefs.jellyfinAccessToken.isBlank()) {
                        context.getString(R.string.jellyfin_session_expired)
                    } else if (prefs.jellyfinUrl.isBlank()) {
                        context.getString(R.string.setting_text_b961f1617ccf)
                    } else {
                        context.getString(R.string.setting_text_f4eae20f544f)
                    }
                    row(3, context.getString(R.string.setting_text_417181d1aebb), loginSubtitle, Icons.Default.AccountCircle,
                        accountUp, next, action = onEditJellyfin)
                }
                if (showLink) {
                    row(4, "HonoLink · Quick Connect", stringResource(if (jellyfinConnected) R.string.honolink_status_paired else R.string.honolink_remote),
                        ImageVector.vectorResource(R.drawable.ic_honolink_logo), itemRs[3], FocusRequester.Cancel) {
                        if (jellyfinUseSharedServer && !jellyfinConnected) onRequireOwnerGuard(onJellyfinHonoLink)
                        else onJellyfinHonoLink()
                    }
                }
            }
        } else if (detail != null) {
            val isKonomiDetail = detail == ConnectionSource.KONOMITV
            val showHonomiConnectionMode = isKonomiDetail && (hasMultipleProfiles || !honomiUseSharedServer)
            val requiresOwnerForAddress = !isKonomiDetail || honomiUseSharedServer
            row(0, context.getString(R.string.setting_text_ceb84a0388bd), "", Icons.AutoMirrored.Filled.ArrowBack,
                FocusRequester.Cancel, itemRs[1]) { returnToSources() }
            row(1, context.getString(R.string.setting_text_8b8e9508a75e), "", Icons.Default.QrCode,
                itemRs[0], when {
                    showHonomiConnectionMode -> modeFocus
                    isKonomiDetail -> discoveryFocus
                    else -> itemRs[2]
                }) {
                if (requiresOwnerForAddress) onRequireOwnerGuard { onWebSetup(detail) }
                else onWebSetup(detail)
            }
            if (showHonomiConnectionMode) {
                SettingsSection(context.getString(R.string.profile_backend_connection_mode)) {
                    SettingItem(
                        title = context.getString(R.string.profile_backend_connection_mode),
                        value = context.getString(
                            if (honomiUseSharedServer) R.string.profile_backend_use_shared
                            else R.string.profile_backend_use_dedicated,
                        ),
                        icon = Icons.Default.Dns,
                        modifier = Modifier.focusRequester(modeFocus).focusProperties {
                            left = sidebarR; up = itemRs[1]; down = discoveryFocus
                        },
                        onClick = { onClick(modeFocus); onSelectHonomiConnectionMode() },
                    )
                }
            }
            SettingsSection(context.getString(R.string.setting_text_e9f5741c1c36)) {
                if (isKonomiDetail) {
                    SettingItem(context.getString(R.string.setting_text_ce86cb5673ac), "", Icons.Default.Search,
                        modifier = Modifier.focusRequester(discoveryFocus).focusProperties {
                            left = sidebarR
                            up = if (showHonomiConnectionMode) modeFocus else itemRs[1]
                            down = itemRs[2]
                        }, onClick = {
                            onClick(discoveryFocus)
                            if (requiresOwnerForAddress) onRequireOwnerGuard { onSearchServers(false) }
                            else onSearchServers(false)
                        })
                }
                val (hostField, portField) = when (detail) {
                    ConnectionSource.KONOMITV -> ConnectionField.KONOMI_IP to ConnectionField.KONOMI_PORT
                    ConnectionSource.EDCB -> ConnectionField.EDCB_IP to ConnectionField.EDCB_TCP_PORT
                    ConnectionSource.EPGSTATION -> ConnectionField.EPGSTATION_IP to ConnectionField.EPGSTATION_PORT
                    ConnectionSource.MIRAKURUN -> ConnectionField.MIRAKURUN_IP to ConnectionField.MIRAKURUN_PORT
                    ConnectionSource.TIF -> error("TV input has no network fields")
                }
                val host = when (detail) {
                    ConnectionSource.KONOMITV -> prefs.konomiIp.takeUnless {
                        it == ConnectionSourcePolicy.KONOMI_PLACEHOLDER || it.endsWith(".honolink.invalid")
                    }.orEmpty()
                    ConnectionSource.EDCB -> prefs.edcbIp
                    ConnectionSource.EPGSTATION -> prefs.epgStationIp
                    ConnectionSource.MIRAKURUN -> prefs.mirakurunIp
                    ConnectionSource.TIF -> error("TV input has no network address")
                }
                val port = when (detail) {
                    ConnectionSource.KONOMITV -> prefs.konomiPort
                    ConnectionSource.EDCB -> prefs.edcbPort
                    ConnectionSource.EPGSTATION -> prefs.epgStationPort
                    ConnectionSource.MIRAKURUN -> prefs.mirakurunPort
                    ConnectionSource.TIF -> error("TV input has no network port")
                }
                row(2, context.getString(R.string.setting_text_b2197f34b8dd), host.ifBlank { context.getString(R.string.appstrings_settings_value_unset) }, Icons.Default.Link,
                    if (isKonomiDetail) discoveryFocus else itemRs[1], itemRs[3]) {
                    if (requiresOwnerForAddress) onRequireOwnerGuard { onEdit(hostField, host) }
                    else onEdit(hostField, host)
                }
                val portTitle = context.getString(if (detail == ConnectionSource.EDCB) R.string.setting_connection_tcp_label else R.string.setting_connection_port_label)
                val portDown = when {
                    detail == ConnectionSource.MIRAKURUN || detail == ConnectionSource.EPGSTATION -> FocusRequester.Cancel
                    isKonomiDetail && !honomiUseSharedServer -> headerFocus
                    else -> itemRs[4]
                }
                row(3, portTitle, port, Icons.Default.Numbers, itemRs[2], portDown) {
                    if (requiresOwnerForAddress) onRequireOwnerGuard { onEdit(portField, port) }
                    else onEdit(portField, port)
                }
                if (isKonomiDetail && !honomiUseSharedServer) {
                    val headerName = availableHeaderProfiles
                        .firstOrNull { it.id == honomiCustomHeaderProfileId }
                        ?.name
                        ?: context.getString(R.string.profile_backend_header_none)
                    SettingItem(
                        title = context.getString(R.string.profile_backend_header_profile),
                        value = headerName,
                        icon = Icons.Default.Security,
                        modifier = Modifier.focusRequester(headerFocus).focusProperties {
                            left = sidebarR; up = itemRs[3]; down = itemRs[4]
                        },
                        onClick = { onClick(headerFocus); onSelectHonomiCustomHeaderProfile() },
                    )
                } else if (isKonomiDetail && !isOwnerOrElevated) {
                    Text(
                        text = context.getString(R.string.profile_backend_shared_edit_owner_only),
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textMuted,
                        modifier = Modifier.padding(horizontal = 8.dp),
                    )
                }
                if (detail == ConnectionSource.EDCB) {
                    row(4, context.getString(R.string.setting_text_aa35aa67578b), prefs.edcbHttpPort, Icons.Default.Numbers,
                        itemRs[3], itemRs[5]) {
                        onRequireOwnerGuard { onEdit(ConnectionField.EDCB_HTTP_PORT, prefs.edcbHttpPort) }
                    }
                }
            }
            if (isKonomiDetail) {
                SettingsSection(context.getString(R.string.setting_text_1de2806c53b2)) {
                    val accountUp = if (!honomiUseSharedServer) headerFocus else itemRs[3]
                    row(4, if (honomiUserName == null) context.getString(R.string.setting_text_417181d1aebb) else context.getString(R.string.setting_text_33dedd9357ad),
                        honomiUserName ?: context.getString(R.string.setting_text_c9dfbb095c85), Icons.Default.AccountCircle,
                        accountUp, if (honoLinkAvailable) itemRs[5] else FocusRequester.Cancel, action = onHonomiAccountClick)
                    if (honoLinkAvailable) {
                        row(5, "HonoLink", honoLinkStatus.ifBlank { stringResource(R.string.honolink_remote) },
                            ImageVector.vectorResource(R.drawable.ic_honolink_logo),
                            itemRs[4], FocusRequester.Cancel, action = onHonoLink)
                    }
                }
            }
            if (detail == ConnectionSource.EDCB) {
                SettingsSection(context.getString(R.string.setting_text_d74e30bbea2f)) {
                    row(5, context.getString(R.string.setting_text_cf052f45502d),
                        if (prefs.edcbRecordPlayMethod == "DIRECT") context.getString(R.string.setting_text_a5516dd41721) else context.getString(R.string.setting_text_bf413d783a35),
                        Icons.Default.PlayCircleOutline, itemRs[4], FocusRequester.Cancel) {
                        onRequireOwnerGuard(onSelectEdcbPlayMethod)
                    }
                }
            }
        } else {
            row(0, context.getString(R.string.setting_text_8b8e9508a75e), "", Icons.Default.QrCode, FocusRequester.Cancel, itemRs[1]) {
                onRequireOwnerGuard { onWebSetup(null) }
            }
            // Section 1: TV Servers
            SettingsSection(context.getString(R.string.mobile_initial_setup_tv_backends)) {
                val tvSources = ConnectionSource.entries.filter { it != ConnectionSource.TIF }
                tvSources.forEachIndexed { index, entry ->
                    val sourceStatus = if (entry in configured) {
                        val endpoint = when (entry) {
                            ConnectionSource.KONOMITV -> ConnectionSourcePolicy.sourceEndpointLabel(
                                prefs.konomiIp,
                                prefs.konomiPort,
                                honomiUserName,
                            )
                            ConnectionSource.EDCB -> ConnectionSourcePolicy.sourceEndpointLabel(
                                prefs.edcbIp,
                                prefs.edcbPort,
                            )
                            ConnectionSource.EPGSTATION -> ConnectionSourcePolicy.sourceEndpointLabel(
                                prefs.epgStationIp,
                                prefs.epgStationPort,
                            )
                            ConnectionSource.MIRAKURUN -> ConnectionSourcePolicy.sourceEndpointLabel(
                                prefs.mirakurunIp,
                                prefs.mirakurunPort,
                            )
                            ConnectionSource.TIF -> ""
                        }
                        endpoint.ifBlank { context.getString(R.string.setting_text_d438a5e4cc65) }
                    } else {
                        context.getString(R.string.appstrings_settings_value_unset)
                    }
                    val isLastTvSource = index == tvSources.lastIndex
                    val downTarget = if (isLastTvSource) itemRs[6] else itemRs[index + 2]
                    row(index + 1, entry.label, sourceStatus,
                        when (entry) {
                            ConnectionSource.KONOMITV -> ImageVector.vectorResource(com.beeregg2001.komorebi.R.drawable.ic_konomitv_logo)
                            ConnectionSource.MIRAKURUN -> ImageVector.vectorResource(com.beeregg2001.komorebi.R.drawable.ic_mirakurun_logo)
                            ConnectionSource.EDCB, ConnectionSource.EPGSTATION, ConnectionSource.TIF -> Icons.Default.Dns
                        },
                        itemRs[index],
                        downTarget) {
                        origin = index + 1; source = entry; navigating = true
                    }
                }
            }
            // Section 2: Media Library (Jellyfin + SMB)
            SettingsSection(context.getString(R.string.mobile_initial_setup_media_library)) {
                val jellyfinConnected = prefs.jellyfinEnabled &&
                    prefs.jellyfinUrl.isNotBlank() &&
                    prefs.jellyfinAccessToken.isNotBlank()
                val jellyfinStatus = when {
                    jellyfinConnected -> {
                        val host = ConnectionSourcePolicy.jellyfinHostLabel(prefs.jellyfinUrl)
                        if (prefs.jellyfinUsername.isNotBlank() && host.isNotBlank()) {
                            "${prefs.jellyfinUsername} @ $host"
                        } else {
                            context.getString(R.string.setting_text_975e90dbbccd)
                        }
                    }
                    prefs.jellyfinUrl.isNotBlank() -> context.getString(R.string.setting_text_8a85b6ca081a)
                    else -> context.getString(R.string.appstrings_settings_value_unset)
                }
                row(6, "Jellyfin", jellyfinStatus,
                    ImageVector.vectorResource(com.beeregg2001.komorebi.R.drawable.ic_jellyfin_logo),
                    itemRs[4],
                    itemRs[7]) {
                    origin = 6; jellyfinDetail = true; navigating = true
                }
                row(7, context.getString(R.string.setting_text_97dd2e9353fa), "", Icons.Default.Add,
                    itemRs[6], smbItemRs.firstOrNull() ?: itemRs[8], action = onAddSmbServer)
                if (prefs.smbServerList.isEmpty()) {
                    Text(stringResource(R.string.setting_text_0d27a6943c5b), modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                        style = MaterialTheme.typography.bodyMedium, color = colors.textSecondary.copy(0.6f))
                }
                prefs.smbServerList.forEachIndexed { index, server ->
                    val requester = smbItemRs[index]
                    val shareBadge = context.getString(
                        if (server.effectiveShared) R.string.smb_share_badge_shared
                        else R.string.smb_share_badge_private,
                    )
                    SettingItem(server.name, "${server.ip} · $shareBadge", Icons.Default.Storage,
                        modifier = Modifier.focusRequester(requester).focusProperties {
                            left = sidebarR
                            up = if (index == 0) itemRs[7] else smbItemRs[index - 1]
                            down = smbItemRs.getOrNull(index + 1) ?: itemRs[8]
                        }, onClick = {
                            onClick(requester)
                            if (server.effectiveShared && !isOwnerOrElevated) {
                                onRequireOwnerGuard { onSmbServerClick(server) }
                            } else {
                                onSmbServerClick(server)
                            }
                        })
                }
            }
            // Section 3: Main System & Live Source
            val selected = ConnectionSourcePolicy.resolve(prefs.backendType, selectable)
            SettingsSection(context.getString(R.string.mobile_connection_advanced)) {
                row(8, context.getString(R.string.setting_text_38c8f72777e6),
                    selectable.firstOrNull { it.backend == selected }?.label ?: context.getString(R.string.appstrings_settings_value_unset),
                    Icons.Default.CheckCircle,
                    smbItemRs.lastOrNull() ?: itemRs[7],
                    if (selected == ConnectionSource.TIF.backend) tifFirst else itemRs[9], enabled = canSelectMain) {
                    onRequireOwnerGuard { onSelectBackend(selectable) }
                }
                if (selected == ConnectionSource.TIF.backend) {
                    TifInputSettings(onRefresh = onRefreshTif, first = tifFirst, last = tifLast,
                        before = itemRs[8], after = itemRs[9], sidebar = sidebarR)
                }
                row(9, context.getString(R.string.setting_text_1968a5940b51), when (prefs.preferredSource) {
                    "MIRAKURUN" -> context.getString(R.string.setting_text_b51d54cba36b)
                    "EDCB" -> context.getString(R.string.setting_text_24f716711ca3)
                    else -> context.getString(R.string.setting_text_21d8a7da1640)
                }, Icons.Default.PriorityHigh,
                    if (selected == ConnectionSource.TIF.backend) tifLast else itemRs[8],
                    if (honoLinkAvailable) itemRs[5] else itemRs[10]) {
                    onRequireOwnerGuard(onSelectSrc)
                }
            }
            // Section 4: Advanced (HonoLink, Header Profiles, Trust self-signed SSL)
            SettingsSection(context.getString(R.string.mobile_connection_section_advanced)) {
                if (honoLinkAvailable) {
                    row(5, "HonoLink", honoLinkStatus.ifBlank { stringResource(R.string.honolink_status_ready) },
                        ImageVector.vectorResource(R.drawable.ic_honolink_logo), itemRs[9], itemRs[10], action = onHonoLink)
                }
                row(10, context.getString(R.string.mobile_header_profiles_title),
                    context.getString(R.string.setting_text_8b8e9508a75e),
                    Icons.Default.QrCode, if (honoLinkAvailable) itemRs[5] else itemRs[9], itemRs[11]) {
                    onRequireOwnerGuard(onEditCloudflareAccess)
                }
                row(
                    11,
                    context.getString(R.string.setting_text_9333a38bb0cd),
                    if (prefs.trustLocalSelfSignedCerts) "ON" else "OFF",
                    Icons.Default.Security,
                    itemRs[10],
                    FocusRequester.Cancel,
                ) {
                    onRequireOwnerGuard {
                        onToggleTrustLocalSelfSignedCerts(!prefs.trustLocalSelfSignedCerts)
                    }
                }
            }
        }
    }
}
