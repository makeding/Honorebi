@file:OptIn(ExperimentalComposeUiApi::class, ExperimentalTvMaterial3Api::class)

package com.beeregg2001.komorebi.ui.setting

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.runtime.Composable
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.tv.material3.ExperimentalTvMaterial3Api
import com.beeregg2001.komorebi.R
import com.beeregg2001.komorebi.data.ConnectionSourcePolicy
import com.beeregg2001.komorebi.data.SettingsRepository
import com.beeregg2001.komorebi.setup.discoverServers
import com.beeregg2001.komorebi.ui.components.LocalShowToast
import com.beeregg2001.komorebi.viewmodel.ChannelViewModel
import com.beeregg2001.komorebi.viewmodel.ProfileUiState
import com.beeregg2001.komorebi.viewmodel.ProfileViewModel
import com.beeregg2001.komorebi.viewmodel.SettingsViewModel
import kotlinx.coroutines.launch

@Composable
internal fun ColumnScope.ConnectionCategorySection(
    controller: SettingNavigationController,
    prefs: SettingPreferences,
    repository: SettingsRepository,
    viewModel: SettingsViewModel,
    channelViewModel: ChannelViewModel,
    profileViewModel: ProfileViewModel,
    profileUiState: ProfileUiState,
    mainScrollState: ScrollState,
    honomiUserName: String?,
    onHonomiAccountClick: () -> Unit,
    smbItemRs: List<FocusRequester>,
    requireOwnerGuard: (() -> Unit) -> Unit,
) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val showToast = LocalShowToast.current
    val focusRequesters = controller.focusRequesters
    val cloudflareAccessConfig by repository.cloudflareAccessConfiguration.collectAsStateWithLifecycle()
    val availableHeaderProfiles = remember(cloudflareAccessConfig) {
        cloudflareAccessConfig.headerProfiles?.settings?.profiles.orEmpty()
    }
    val activeProfile = profileUiState.activeProfile
    val honomiUseShared = activeProfile.honomiAccount.useSharedServer
    val honomiCustomHeaderId = activeProfile.honomiAccount.customHeaderProfileId
    val jellyfinUseShared = activeProfile.jellyfinAccount.useSharedServer
    val jellyfinCustomHeaderId = activeProfile.jellyfinAccount.customHeaderProfileId

    ConnectionSettingsContent(
        prefs = prefs,
        onSearchServers = { jellyfin ->
            scope.launch {
                showToast(context.getString(R.string.setting_text_58df6e89ae8c))
                try {
                    val servers = discoverServers(if (jellyfin) "JELLYFIN" else "HONOMITV")
                    if (servers.isEmpty()) {
                        showToast(context.getString(R.string.setting_text_6dc0035c7f90))
                    } else {
                        controller.activeDialog = SettingDialogState.Selection(
                            context.getString(R.string.setting_text_8dbe41cee85a),
                            servers.map { "${it.name} (${it.address}${if (it.port != 0) ":${it.port}" else ""})" to it.address },
                            "",
                        ) { address ->
                            val selected = servers.first { it.address == address }
                            if (jellyfin) {
                                if (!jellyfinUseShared) {
                                    profileViewModel.updateJellyfinBackendConfig(
                                        profileId = activeProfile.id,
                                        useSharedServer = false,
                                        customUrl = selected.address,
                                        customHeaderProfileId = jellyfinCustomHeaderId,
                                    )
                                } else {
                                    viewModel.updateJellyfinUrl(selected.address)
                                }
                            } else {
                                if (!honomiUseShared) {
                                    profileViewModel.updateHonomiBackendConfig(
                                        profileId = activeProfile.id,
                                        useSharedServer = false,
                                        customIp = selected.address,
                                        customPort = selected.port.toString(),
                                        customHeaderProfileId = honomiCustomHeaderId,
                                    )
                                } else {
                                    viewModel.updateKonomiIp(selected.address)
                                    viewModel.updateKonomiPort(selected.port.toString())
                                }
                            }
                        }
                    }
                } catch (error: Exception) {
                    showToast(context.getString(R.string.setting_text_0013c3f404a7, error.message))
                }
            }
        },
        honomiUserName = honomiUserName,
        onHonomiAccountClick = onHonomiAccountClick,
        onAddSmbServer = { controller.activeDialog = SettingDialogState.SmbSetup(null) },
        onSmbServerClick = { controller.activeDialog = SettingDialogState.SmbAction(it) },
        smbItemRs = smbItemRs,
        onSelectEdcbPlayMethod = {
            controller.activeDialog = SettingDialogState.Selection(
                context.getString(R.string.setting_text_cf052f45502d),
                listOf(
                    context.getString(R.string.setting_text_bf413d783a35) to "API",
                    context.getString(R.string.setting_text_a5516dd41721) to "DIRECT",
                ),
                prefs.edcbRecordPlayMethod,
            ) { viewModel.updateEdcbRecordPlayMethod(it) }
        },
        onWebSetup = { controller.activeDialog = SettingDialogState.ConnectionSetup(it?.backend) },
        onEdit = { title, value ->
            val displayTitle = when (title) {
                "Jellyfin (サーバー URL)" -> context.getString(R.string.setting_connection_jellyfin_url)
                "KonomiTV (IPアドレス)" -> context.getString(R.string.setting_connection_ip, "KonomiTV")
                "EDCB (IPアドレス)" -> context.getString(R.string.setting_connection_ip, "EDCB")
                "Mirakurun (IPアドレス)" -> context.getString(R.string.setting_connection_ip, "Mirakurun")
                "KonomiTV (ポート)" -> context.getString(R.string.setting_connection_port, "KonomiTV")
                "Mirakurun (ポート)" -> context.getString(R.string.setting_connection_port, "Mirakurun")
                "EDCB (TCPポート)" -> context.getString(R.string.setting_connection_tcp_port)
                "EDCB (HTTP/HTTPSポート)" -> context.getString(R.string.setting_connection_http_port)
                else -> error("Unknown connection field: $title")
            }
            controller.activeDialog = SettingDialogState.Input(displayTitle, value) { input ->
                when (title) {
                    "KonomiTV (IPアドレス)" -> {
                        if (!honomiUseShared) {
                            profileViewModel.updateHonomiBackendConfig(
                                profileId = activeProfile.id,
                                useSharedServer = false,
                                customIp = input,
                                customPort = prefs.konomiPort,
                                customHeaderProfileId = honomiCustomHeaderId,
                            )
                        } else {
                            viewModel.updateKonomiIp(input)
                        }
                    }
                    "KonomiTV (ポート)" -> {
                        if (!honomiUseShared) {
                            profileViewModel.updateHonomiBackendConfig(
                                profileId = activeProfile.id,
                                useSharedServer = false,
                                customIp = prefs.konomiIp,
                                customPort = input,
                                customHeaderProfileId = honomiCustomHeaderId,
                            )
                        } else {
                            viewModel.updateKonomiPort(input)
                        }
                    }
                    "EDCB (IPアドレス)" -> viewModel.updateEdcbIp(input)
                    "EDCB (TCPポート)" -> viewModel.updateEdcbPort(input)
                    "Mirakurun (IPアドレス)" -> viewModel.updateMirakurunIp(input)
                    "Jellyfin (サーバー URL)" -> {
                        if (input.isNotBlank() &&
                            ConnectionSourcePolicy.normalizeJellyfinUrl(input).isBlank()
                        ) {
                            showToast(context.getString(R.string.setting_text_4f39be1728bb))
                        } else if (!jellyfinUseShared) {
                            profileViewModel.updateJellyfinBackendConfig(
                                profileId = activeProfile.id,
                                useSharedServer = false,
                                customUrl = input,
                                customHeaderProfileId = jellyfinCustomHeaderId,
                            )
                        } else {
                            viewModel.updateJellyfinUrl(input)
                        }
                    }
                    else -> {
                        val key = when (title) {
                            "EDCB (HTTP/HTTPSポート)" -> SettingsRepository.EDCB_HTTP_PORT
                            "Mirakurun (ポート)" -> SettingsRepository.MIRAKURUN_PORT
                            else -> error("Unknown connection field: $title")
                        }
                        viewModel.updateConnectionField(key, input)
                    }
                }
            }
        },
        onSelectBackend = { sources ->
            controller.activeDialog = SettingDialogState.Selection(
                context.getString(R.string.setting_text_38c8f72777e6),
                sources.map { it.label to it.backend },
                prefs.backendType,
            ) { viewModel.updateBackendType(it) }
        },
        onRefreshTif = { channelViewModel.fetchChannels() },
        onSelectSrc = {
            controller.activeDialog = SettingDialogState.Selection(
                context.getString(R.string.appstrings_settings_item_preferred_source),
                listOf(
                    context.getString(R.string.setting_text_21d8a7da1640) to "KONOMITV",
                    context.getString(R.string.setting_text_b51d54cba36b) to "MIRAKURUN",
                    context.getString(R.string.setting_text_24f716711ca3) to "EDCB",
                ),
                prefs.preferredSource,
            ) { value ->
                scope.launch {
                    repository.saveString(SettingsRepository.PREFERRED_STREAM_SOURCE, value)
                }
            }
        },
        onEditCloudflareAccess = {
            controller.activeDialog = SettingDialogState.ConnectionSetup("HEADERS")
        },
        onEditJellyfin = {
            if (prefs.jellyfinUrl.isBlank()) {
                showToast(context.getString(R.string.setting_text_b961f1617ccf))
            } else {
                controller.activeDialog = SettingDialogState.JellyfinConnection
            }
        },
        onWebSetupJellyfin = {
            controller.activeDialog = SettingDialogState.ConnectionSetup("JELLYFIN")
        },
        onLogoutJellyfin = {
            viewModel.disconnectJellyfin(keepUrl = true)
            showToast(context.getString(R.string.setting_text_fa76a3a5c517))
        },
        onToggleTrustLocalSelfSignedCerts = { enabled ->
            if (enabled) {
                controller.activeDialog = SettingDialogState.ConfirmClear(
                    context.getString(R.string.setting_self_signed_warning_title),
                    context.getString(R.string.setting_self_signed_warning_message),
                    confirmButtonText = context.getString(R.string.setting_text_3a2bb8c35fca),
                ) {
                    scope.launch {
                        repository.setTrustLocalSelfSignedCerts(true)
                    }
                }
            } else {
                scope.launch {
                    repository.setTrustLocalSelfSignedCerts(false)
                }
            }
        },
        itemRs = focusRequesters.itemRequesters(SettingsCategory.CONNECTION),
        sidebarR = focusRequesters.categoryRequester(SettingsCategory.CONNECTION),
        scrollState = mainScrollState,
        isDialogOpen = controller.isDialogOpen,
        onClick = { controller.recordRestoreTarget(it, SettingsCategory.CONNECTION) },
        tifIntegrationEnabled = prefs.tifIntegrationEnabled,
        hasMultipleProfiles = profileUiState.profiles.size > 1,
        isOwnerOrElevated = profileUiState.canModifyOwnerProtected,
        honomiUseSharedServer = honomiUseShared,
        honomiCustomHeaderProfileId = honomiCustomHeaderId,
        jellyfinUseSharedServer = jellyfinUseShared,
        jellyfinCustomHeaderProfileId = jellyfinCustomHeaderId,
        availableHeaderProfiles = availableHeaderProfiles,
        onSelectHonomiConnectionMode = {
            controller.activeDialog = SettingDialogState.Selection(
                title = context.getString(R.string.profile_backend_connection_mode),
                options = listOf(
                    context.getString(R.string.profile_backend_use_shared) to "SHARED",
                    context.getString(R.string.profile_backend_use_dedicated) to "DEDICATED",
                ),
                current = if (honomiUseShared) "SHARED" else "DEDICATED",
            ) { choice ->
                profileViewModel.updateHonomiBackendConfig(
                    profileId = activeProfile.id,
                    useSharedServer = choice == "SHARED",
                    customIp = activeProfile.honomiAccount.customIp,
                    customPort = activeProfile.honomiAccount.customPort,
                    customHeaderProfileId = activeProfile.honomiAccount.customHeaderProfileId,
                )
            }
        },
        onSelectHonomiCustomHeaderProfile = {
            val options = listOf(context.getString(R.string.profile_backend_header_none) to "") +
                availableHeaderProfiles.map { it.name to it.id }
            controller.activeDialog = SettingDialogState.Selection(
                title = context.getString(R.string.profile_backend_header_profile),
                options = options,
                current = honomiCustomHeaderId.orEmpty(),
            ) { selectedId ->
                profileViewModel.updateHonomiBackendConfig(
                    profileId = activeProfile.id,
                    useSharedServer = false,
                    customIp = activeProfile.honomiAccount.customIp,
                    customPort = activeProfile.honomiAccount.customPort,
                    customHeaderProfileId = selectedId.ifBlank { null },
                )
            }
        },
        onSelectJellyfinConnectionMode = {
            controller.activeDialog = SettingDialogState.Selection(
                title = context.getString(R.string.profile_backend_connection_mode),
                options = listOf(
                    context.getString(R.string.profile_backend_use_shared) to "SHARED",
                    context.getString(R.string.profile_backend_use_dedicated) to "DEDICATED",
                ),
                current = if (jellyfinUseShared) "SHARED" else "DEDICATED",
            ) { choice ->
                profileViewModel.updateJellyfinBackendConfig(
                    profileId = activeProfile.id,
                    useSharedServer = choice == "SHARED",
                    customUrl = activeProfile.jellyfinAccount.customUrl,
                    customHeaderProfileId = activeProfile.jellyfinAccount.customHeaderProfileId,
                )
            }
        },
        onSelectJellyfinCustomHeaderProfile = {
            val options = listOf(context.getString(R.string.profile_backend_header_none) to "") +
                availableHeaderProfiles.map { it.name to it.id }
            controller.activeDialog = SettingDialogState.Selection(
                title = context.getString(R.string.profile_backend_header_profile),
                options = options,
                current = jellyfinCustomHeaderId.orEmpty(),
            ) { selectedId ->
                profileViewModel.updateJellyfinBackendConfig(
                    profileId = activeProfile.id,
                    useSharedServer = false,
                    customUrl = activeProfile.jellyfinAccount.customUrl,
                    customHeaderProfileId = selectedId.ifBlank { null },
                )
            }
        },
        onRequireOwnerGuard = requireOwnerGuard,
    )
}
