@file:OptIn(ExperimentalComposeUiApi::class, ExperimentalTvMaterial3Api::class)

package com.beeregg2001.komorebi.ui.setting

import com.beeregg2001.komorebi.R
import android.os.Build
import android.webkit.WebStorage
import androidx.annotation.RequiresApi
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalConfiguration
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import androidx.tv.material3.ExperimentalTvMaterial3Api
import com.beeregg2001.komorebi.common.AppStrings
import com.beeregg2001.komorebi.data.DataBroadcastingPrefectures
import com.beeregg2001.komorebi.data.DataBroadcastingSettings
import com.beeregg2001.komorebi.data.DataBroadcastingVirtualRemoteMode
import com.beeregg2001.komorebi.data.PlayerClockMode
import com.beeregg2001.komorebi.data.SettingsRepository
import com.beeregg2001.komorebi.data.StartupFocusTarget
import com.beeregg2001.komorebi.data.model.Channel
import com.beeregg2001.komorebi.data.model.NHKExclusionMode
import com.beeregg2001.komorebi.data.model.StreamQuality
import com.beeregg2001.komorebi.data.profile.ProfileStartupBehavior
import com.beeregg2001.komorebi.ui.components.DialogActionRole
import com.beeregg2001.komorebi.ui.components.LocalShowToast
import com.beeregg2001.komorebi.ui.player.DanmakuEngineMode
import com.beeregg2001.komorebi.util.AppRestart
import com.beeregg2001.komorebi.viewmodel.ChannelViewModel
import com.beeregg2001.komorebi.viewmodel.ProfileUiState
import com.beeregg2001.komorebi.viewmodel.ProfileViewModel
import com.beeregg2001.komorebi.viewmodel.SettingsViewModel
import kotlinx.coroutines.launch
import java.io.File

@OptIn(ExperimentalFoundationApi::class)
internal object AppInfoBringIntoViewSpec : BringIntoViewSpec {
    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float =
        when {
            offset < 0f -> offset
            offset + size > containerSize -> offset + size - containerSize
            else -> 0f
        }
}

internal fun resolveSettingThemeSeason(themeName: String): String = when (themeName) {
    "SPRING", "SPRING_LIGHT" -> "SPRING"
    "SUMMER", "SUMMER_LIGHT" -> "SUMMER"
    "AUTUMN", "AUTUMN_LIGHT" -> "AUTUMN"
    "WINTER_DARK", "WINTER_LIGHT" -> "WINTER"
    "EPG_BLUE", "EPG_BLUE_LIGHT" -> "BLUE"
    "KOMOREBI", "KOMOREBI_DAY", "KOMOREBI_NIGHT" -> "KOMOREBI"
    "KYLE", "KYLE_DAY", "KYLE_NIGHT" -> "KYLE"
    else -> "DEFAULT"
}

internal fun isLightSettingTheme(themeName: String): Boolean =
    themeName.contains("LIGHT") || themeName == "HIGHTONE"

@RequiresApi(Build.VERSION_CODES.O)
@Composable
internal fun ColumnScope.SettingCategoryContentHost(
    activeCategory: SettingsCategory,
    controller: SettingNavigationController,
    prefs: SettingPreferences,
    repository: SettingsRepository,
    viewModel: SettingsViewModel,
    channelViewModel: ChannelViewModel,
    profileViewModel: ProfileViewModel,
    profileUiState: ProfileUiState,
    profileAvatarFiles: Map<String, File>,
    profileMemberRs: List<FocusRequester>,
    onOpenProfilePicker: () -> Unit,
    mainScrollState: ScrollState,
    flatChannels: List<Channel>,
    availableQualities: List<StreamQuality>,
    playerUiMode: String,
    autoCmSkip: String,
    recordedSeekStepSeconds: Int,
    preferOriginalMpegTs: String,
    receiveBetaUpdates: Boolean,
    debugMenuEnabled: Boolean,
    playerDrmEnabled: Boolean,
    honomiUserName: String?,
    onHonomiAccountClick: () -> Unit,
    homeEnvironment: HomeEnvironment,
    isDefaultHome: Boolean,
    onRefreshDefaultHome: () -> Unit,
    tifSupported: Boolean,
    pipSupported: Boolean,
    screensaverEnabled: Boolean,
    screensaverShowUpcoming: Boolean,
    screensaverTimeout: Int,
    screensaverPlayerTimeout: Int,
    screensaverPlayerStyle: String,
    playerEndSleepMinutes: Int,
    screensaverSleepMinutes: Int = 0,
    noSignalAllowSleep: Boolean = false,
    screensaverInterval: Int,
    screensaverTransition: String,
    screensaverImageCount: Int,
    batchItemRs: List<FocusRequester>,
    smbItemRs: List<FocusRequester>,
    onClearLastChannel: () -> Unit,
    onClearWatchHistory: (includeCloud: Boolean) -> Unit,
    onOpenWhatsNew: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    LocalConfiguration.current
    val appLanguage = AppCompatDelegate.getApplicationLocales().toLanguageTags()
    val languageOptions = listOf(
        context.getString(R.string.setting_language_system) to "",
        "日本語" to "ja",
        "English" to "en",
        "简体中文" to "zh-CN",
        "繁體中文" to "zh-TW",
    )
    val showToast = LocalShowToast.current
    val focusRequesters = controller.focusRequesters
    val cloudflareAccessConfig by repository.cloudflareAccessConfiguration.collectAsState()
    val availableHeaderProfiles = remember(cloudflareAccessConfig) {
        cloudflareAccessConfig.headerProfiles?.settings?.profiles.orEmpty()
    }
    val requireOwnerGuard: (() -> Unit) -> Unit = { action ->
        if (profileUiState.canModifyOwnerProtected) {
            action()
        } else {
            controller.activeDialog = SettingDialogState.OwnerGuard(onAuthorized = action)
        }
    }
    val themeSeason = resolveSettingThemeSeason(prefs.currentThemeName)
    val isLightTheme = isLightSettingTheme(prefs.currentThemeName)

    val openCommentLayerDialog = {
        controller.activeDialog = SettingDialogState.Selection(
            context.getString(R.string.appstrings_dialog_layer_order_title),
            listOf(
                context.getString(R.string.appstrings_dialog_layer_comment_top) to "CommentOnTop",
                context.getString(R.string.appstrings_dialog_layer_subtitle_top) to "SubtitleOnTop",
            ),
            prefs.subtitleCommentLayer,
        ) {
            scope.launch {
                repository.saveString(
                    SettingsRepository.SUBTITLE_COMMENT_LAYER,
                    it,
                )
            }
        }
    }

    val openCommentEngineDialog = {
        controller.activeDialog = SettingDialogState.Selection(
            context.getString(R.string.appstrings_dialog_comment_engine_title),
            listOf(
                context.getString(R.string.appstrings_dialog_comment_engine_dfm_hardware) to "DFM_HARDWARE",
                context.getString(R.string.appstrings_dialog_comment_engine_gles) to "GLES",
                context.getString(R.string.appstrings_dialog_comment_engine_dfm) to "DFM",
            ),
            DanmakuEngineMode.fromId(prefs.commentEngine).id,
        ) {
            scope.launch {
                repository.saveString(
                    SettingsRepository.COMMENT_ENGINE,
                    it,
                )
            }
        }
    }

    val startupTabOptions = listOf(
        context.getString(R.string.setting_text_ed28cf13bde2) to "ホーム",
        context.getString(R.string.setting_text_5a7f3c7a75e2) to "ライブ",
        context.getString(R.string.setting_text_c6ae2b3d5bc2) to "アプリ",
        context.getString(R.string.setting_text_22eacaa76e4f) to "放送中",
        context.getString(R.string.setting_text_6f08bb70da36) to "ビデオ",
        context.getString(R.string.setting_text_6659858f019b) to "番組表",
        context.getString(R.string.setting_text_da3cf305c474) to "録画予約",
    )

    when (activeCategory) {
        SettingsCategory.PROFILE -> ProfileSettingsContent(
            registry = profileUiState.registry,
            activeProfile = profileUiState.activeProfile,
            visibleSmbServers = prefs.smbServerList,
            avatarFiles = profileAvatarFiles,
            itemRs = focusRequesters.itemRequesters(SettingsCategory.PROFILE),
            memberItemRs = profileMemberRs,
            sidebarR = focusRequesters.categoryRequester(SettingsCategory.PROFILE),
            onClick = { controller.recordRestoreTarget(it, SettingsCategory.PROFILE) },
            onSwitchProfile = onOpenProfilePicker,
            onEditProfile = { target ->
                val isOtherLocked = target.id != profileUiState.activeProfile.id && !profileUiState.canModifyOwnerProtected
                if (isOtherLocked) {
                    requireOwnerGuard {
                        controller.activeDialog = SettingDialogState.EditProfile(target)
                    }
                } else {
                    controller.activeDialog = SettingDialogState.EditProfile(target)
                }
            },
            onOpenHonomiAccount = {
                if (prefs.konomiIp.isBlank() || prefs.konomiIp == com.beeregg2001.komorebi.data.ConnectionSourcePolicy.KONOMI_PLACEHOLDER) {
                    controller.commitCategory(SettingsCategory.CONNECTION)
                } else {
                    onHonomiAccountClick()
                }
            },
            onOpenJellyfinAccount = {
                if (prefs.jellyfinUrl.isBlank()) {
                    controller.commitCategory(SettingsCategory.CONNECTION)
                } else {
                    controller.activeDialog = SettingDialogState.JellyfinConnection
                }
            },
            onOpenSmbSettings = {
                controller.commitCategory(SettingsCategory.CONNECTION)
            },
            onToggleStartupBehavior = {
                requireOwnerGuard {
                    val nextBehavior = if (profileUiState.registry.startupBehavior == ProfileStartupBehavior.ASK_WHEN_MULTIPLE) {
                        ProfileStartupBehavior.AUTO_ENTER_LAST
                    } else {
                        ProfileStartupBehavior.ASK_WHEN_MULTIPLE
                    }
                    profileViewModel.setStartupBehavior(nextBehavior)
                }
            },
            onAddProfile = {
                controller.activeDialog = SettingDialogState.AddProfile
            },
        )

        SettingsCategory.GENERAL -> GeneralSettingsContent(
            startupTabOptions.firstOrNull { it.second == prefs.startupTab }?.first ?: prefs.startupTab,
            context.getString(prefs.startupFocusTarget.labelRes),
            when (prefs.startupChannel) {
                "OFF" -> context.getString(R.string.appstrings_settings_value_startup_off)
                "LAST_WATCHED" -> context.getString(R.string.appstrings_settings_value_startup_last)
                else -> flatChannels.find { it.id == prefs.startupChannel }?.name
                    ?: prefs.startupChannel
            },
            focusRequesters.itemRequesters(SettingsCategory.GENERAL)[0],
            focusRequesters.itemRequesters(SettingsCategory.GENERAL)[1],
            focusRequesters.itemRequesters(SettingsCategory.GENERAL)[2],
            {
                controller.activeDialog = SettingDialogState.Selection(
                    context.getString(R.string.appstrings_settings_item_startup_tab),
                    startupTabOptions,
                    prefs.startupTab,
                ) {
                    scope.launch {
                        repository.saveString(
                            SettingsRepository.STARTUP_TAB,
                            it,
                        )
                    }
                }
            },
            {
                controller.activeDialog = SettingDialogState.Selection(
                    context.getString(R.string.appstrings_settings_item_startup_focus_target),
                    StartupFocusTarget.entries.map { context.getString(it.labelRes) to it.name },
                    prefs.startupFocusTarget.name,
                ) { viewModel.updateStartupFocusTarget(it) }
            },
            {
                controller.activeDialog = SettingDialogState.Selection(
                    context.getString(R.string.appstrings_dialog_startup_channel_title),
                    (listOf(
                        context.getString(R.string.appstrings_settings_value_startup_off) to "OFF",
                        context.getString(R.string.appstrings_settings_value_startup_last) to "LAST_WATCHED",
                    ) + flatChannels.map { it.name to it.id }),
                    prefs.startupChannel,
                ) { viewModel.updateStartupChannel(it) }
            },
            viewModel.nhkExclusionState.collectAsState().value.mode.displayLabel,
            focusRequesters.itemRequesters(SettingsCategory.GENERAL)[3],
            {
                controller.activeDialog = SettingDialogState.Selection(
                    context.getString(R.string.setting_text_2a8f5a815a91),
                    NHKExclusionMode.entries.map { it.displayLabel to it.name },
                    viewModel.nhkExclusionState.value.mode.name,
                ) { viewModel.setNHKExclusionMode(NHKExclusionMode.fromPreference(it)) }
            },
            prefs.lateNightWatchMode,
            focusRequesters.itemRequesters(SettingsCategory.GENERAL)[4],
            {
                scope.launch {
                    repository.saveString(
                        SettingsRepository.LATE_NIGHT_WATCH_MODE,
                        if (prefs.lateNightWatchMode == "ON") "OFF" else "ON",
                    )
                }
            },
            prefs.spoilerBlurEnabled,
            focusRequesters.itemRequesters(SettingsCategory.GENERAL)[5],
            {
                scope.launch {
                    repository.saveString(
                        SettingsRepository.SPOILER_BLUR_ENABLED,
                        if (prefs.spoilerBlurEnabled == "ON") "OFF" else "ON",
                    )
                }
            },
            prefs.jikkyoFestivalAlert,
            focusRequesters.itemRequesters(SettingsCategory.GENERAL)[6],
            {
                scope.launch {
                    repository.saveString(
                        SettingsRepository.JIKKYO_FESTIVAL_ALERT,
                        if (prefs.jikkyoFestivalAlert == "ON") "OFF" else "ON",
                    )
                }
            },
            prefs.cmPanicZapEnabled,
            focusRequesters.itemRequesters(SettingsCategory.GENERAL)[7],
            {
                scope.launch {
                    repository.saveString(
                        SettingsRepository.CM_PANIC_ZAP_ENABLED,
                        if (prefs.cmPanicZapEnabled == "ON") "OFF" else "ON",
                    )
                }
            },
            prefs.commentWordCounter,
            focusRequesters.itemRequesters(SettingsCategory.GENERAL)[10],
            {
                scope.launch {
                    repository.saveString(
                        SettingsRepository.COMMENT_WORD_COUNTER,
                        if (prefs.commentWordCounter == "ON") "OFF" else "ON",
                    )
                }
            },
            prefs.randomGachaEnabled,
            focusRequesters.itemRequesters(SettingsCategory.GENERAL)[11],
            {
                scope.launch {
                    repository.saveString(
                        SettingsRepository.RANDOM_GACHA_ENABLED,
                        if (prefs.randomGachaEnabled == "ON") "OFF" else "ON",
                    )
                }
            },
            languageOptions.firstOrNull { it.second == appLanguage }?.first ?: context.getString(R.string.setting_language_system),
            focusRequesters.itemRequesters(SettingsCategory.GENERAL)[8],
            {
                controller.activeDialog = SettingDialogState.Selection(
                    context.getString(R.string.setting_language), languageOptions, appLanguage,
                ) { AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(it)) }
            },
            prefs.showBangumiChineseInfo,
            focusRequesters.itemRequesters(SettingsCategory.GENERAL)[9],
            { viewModel.toggleShowBangumiChineseInfo() },
            focusRequesters.categoryRequester(SettingsCategory.GENERAL),
        ) { controller.recordRestoreTarget(it, SettingsCategory.GENERAL) }

        SettingsCategory.CONNECTION -> {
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
                        val servers = com.beeregg2001.komorebi.setup.discoverServers(if (jellyfin) "JELLYFIN" else "HONOMITV")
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
                        showToast(context.getString(R.string.setting_text_0013c3f404a7 , error.message))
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
                    listOf(context.getString(R.string.setting_text_bf413d783a35) to "API", context.getString(R.string.setting_text_a5516dd41721) to "DIRECT"),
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
                                com.beeregg2001.komorebi.data.ConnectionSourcePolicy.normalizeJellyfinUrl(input).isBlank()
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

        SettingsCategory.DEEP_TV -> DeepTvIntegrationSettingsContent(
            supported = tifSupported,
            enabled = prefs.tifIntegrationEnabled,
            lockedByMainSystem = prefs.backendType == "TIF",
            hideEmptyInputs = prefs.tifHideEmptyInputs,
            showTunerInputs = prefs.tifShowTunerInputs,
            noSignalStyle = prefs.tifNoSignalStyle,
            features = prefs.deepTvFeatures,
            pipSupported = pipSupported,
            itemRs = focusRequesters.itemRequesters(SettingsCategory.DEEP_TV),
            sidebarR = focusRequesters.categoryRequester(SettingsCategory.DEEP_TV),
            onToggleFeature = { viewModel.toggleDeepTvFeature(it) },
            onCycleBackgroundPlaybackMode = {
                viewModel.setBackgroundPlaybackMode(
                    prefs.deepTvFeatures.backgroundPlaybackMode.next(pipSupported),
                )
            },
            onToggleEnabled = {
                if (!tifSupported) {
                    showToast(context.getString(R.string.setting_text_a15a0bd98556))
                } else {
                    requireOwnerGuard {
                        viewModel.toggleTifIntegration()
                    }
                }
            },
            onToggleHideEmpty = {
                requireOwnerGuard {
                    viewModel.toggleTifHideEmptyInputs()
                }
            },
            onToggleShowTuners = {
                requireOwnerGuard {
                    scope.launch {
                        repository.saveBoolean(SettingsRepository.TIF_SHOW_TUNER_INPUTS, !prefs.tifShowTunerInputs)
                    }
                }
            },
            onEditNoSignalStyle = {
                controller.activeDialog = SettingDialogState.NoSignalStylePreview
            },
            onRefreshTif = { channelViewModel.fetchChannels() },
            onClick = { controller.recordRestoreTarget(it, SettingsCategory.DEEP_TV) },
            scrollState = mainScrollState,
            isDialogOpen = controller.isDialogOpen,
        )

        SettingsCategory.PLAYBACK -> {
            val smbTitleMode by repository.smbTitleMode.collectAsState(initial = "FRIENDLY")
            val smbSubtitleEnabled by repository.smbSubtitleEnabled.collectAsState(initial = "OFF")
            val smbSubtitleStyle by repository.smbSubtitleStyle.collectAsState(initial = "OUTLINE")
            val smbSubtitleSize by repository.smbSubtitleSize.collectAsState(initial = "MEDIUM")
            val smbTitleModeR = remember { FocusRequester() }
            val smbSubtitleEnabledR = remember { FocusRequester() }
            val smbSubtitleStyleR = remember { FocusRequester() }
            val smbSubtitleSizeR = remember { FocusRequester() }
            PlaybackSettingsContent(
            prefs.liveQuality,
            prefs.videoQuality,
            prefs.liveSubtitleDefault,
            prefs.videoSubtitleDefault,
            prefs.subtitleFont,
            prefs.audioOutputMode,
            playerUiMode,
            autoCmSkip,
            recordedSeekStepSeconds,
            preferOriginalMpegTs,
            prefs.labAllowMirakurunDual,
            availableQualities,
            focusRequesters.itemRequesters(SettingsCategory.PLAYBACK)[0],
            focusRequesters.itemRequesters(SettingsCategory.PLAYBACK)[1],
            focusRequesters.itemRequesters(SettingsCategory.PLAYBACK)[2],
            focusRequesters.itemRequesters(SettingsCategory.PLAYBACK)[3],
            focusRequesters.itemRequesters(SettingsCategory.PLAYBACK)[10],
            focusRequesters.itemRequesters(SettingsCategory.PLAYBACK)[4],
            focusRequesters.itemRequesters(SettingsCategory.PLAYBACK)[6],
            focusRequesters.itemRequesters(SettingsCategory.PLAYBACK)[7],
            focusRequesters.seekStepRequester,
            focusRequesters.itemRequesters(SettingsCategory.PLAYBACK)[8],
            focusRequesters.itemRequesters(SettingsCategory.PLAYBACK)[11],
            focusRequesters.categoryRequester(SettingsCategory.PLAYBACK),
            {
                controller.activeDialog = SettingDialogState.Selection(
                    context.getString(R.string.appstrings_dialog_quality_title),
                    availableQualities.map { it.label to it.value },
                    if (availableQualities.any { it.value == prefs.liveQuality }) prefs.liveQuality else availableQualities.firstOrNull()?.value
                        ?: "",
                ) {
                    scope.launch {
                        repository.saveString(
                            SettingsRepository.LIVE_QUALITY,
                            it,
                        )
                    }
                }
            },
            {
                controller.activeDialog = SettingDialogState.Selection(
                    context.getString(R.string.appstrings_dialog_quality_title),
                    availableQualities.map { it.label to it.value },
                    if (availableQualities.any { it.value == prefs.videoQuality }) prefs.videoQuality else availableQualities.firstOrNull()?.value
                        ?: "",
                ) {
                    scope.launch {
                        repository.saveString(
                            SettingsRepository.VIDEO_QUALITY,
                            it,
                        )
                    }
                }
            },
            {
                scope.launch {
                    repository.saveString(
                        SettingsRepository.LIVE_SUBTITLE_DEFAULT,
                        if (prefs.liveSubtitleDefault == "ON") "OFF" else "ON",
                    )
                }
            },
            {
                scope.launch {
                    repository.saveString(
                        SettingsRepository.VIDEO_SUBTITLE_DEFAULT,
                        if (prefs.videoSubtitleDefault == "ON") "OFF" else "ON",
                    )
                }
            },
            {
                controller.activeDialog = SettingDialogState.Selection(
                    context.getString(R.string.appstrings_dialog_subtitle_font_title),
                    listOf(
                        context.getString(R.string.appstrings_settings_value_font_default) to "default",
                        context.getString(R.string.appstrings_settings_value_font_arib) to "arib",
                    ),
                    prefs.subtitleFont,
                ) {
                    scope.launch {
                        repository.saveString(
                            SettingsRepository.SUBTITLE_FONT,
                            it,
                        )
                    }
                }
            },
            {
                controller.activeDialog = SettingDialogState.Selection(
                    context.getString(R.string.appstrings_dialog_audio_output_title),
                    listOf(
                        context.getString(R.string.appstrings_settings_value_audio_downmix_desc) to "DOWNMIX",
                        context.getString(R.string.appstrings_settings_value_audio_passthrough_desc) to "PASSTHROUGH",
                    ),
                    prefs.audioOutputMode,
                ) {
                    scope.launch {
                        repository.saveString(
                            SettingsRepository.AUDIO_OUTPUT_MODE,
                            it,
                        )
                    }
                }
            },
            {
                controller.activeDialog = SettingDialogState.Selection(
                    context.getString(R.string.setting_text_ff3815a0fe65),
                    listOf(
                        context.getString(R.string.setting_text_5bb56751ab95) to "MODERN",
                        context.getString(R.string.setting_text_56f57f034fa4) to "CLASSIC",
                    ),
                    playerUiMode,
                ) {
                    scope.launch {
                        repository.saveString(
                            SettingsRepository.PLAYER_UI_MODE,
                            it,
                        )
                    }
                }
            },
            {
                controller.activeDialog = SettingDialogState.Selection(
                    context.getString(R.string.setting_text_fba24fb95253),
                    listOf(
                        context.getString(R.string.setting_text_17b500293e98) to "OFF",
                        context.getString(R.string.setting_text_ed71fc0f6bb5) to "MANUAL",
                        context.getString(R.string.setting_text_9a0688084617) to "AUTO",
                    ),
                    autoCmSkip,
                ) {
                    scope.launch {
                        repository.saveString(
                            SettingsRepository.AUTO_CM_SKIP,
                            it,
                        )
                    }
                }
            },
            {
                controller.activeDialog = SettingDialogState.Selection(
                    context.getString(R.string.setting_text_f20d7d5c16cb),
                    listOf(
                        context.getString(R.string.setting_text_855b0c0979af) to "5",
                        context.getString(R.string.setting_text_406e1ddfd881) to "10",
                        context.getString(R.string.setting_text_785fde114bd1) to "15",
                        context.getString(R.string.setting_text_d31f1d5a272b) to "30",
                    ),
                    recordedSeekStepSeconds.toString(),
                ) {
                    scope.launch {
                        repository.saveString(
                            SettingsRepository.RECORDED_SEEK_STEP_SECONDS,
                            it,
                        )
                    }
                }
            },
            {
                scope.launch {
                    repository.saveString(
                        SettingsRepository.PREFER_ORIGINAL_MPEG_TS,
                        if (preferOriginalMpegTs == "ON") "OFF" else "ON",
                    )
                }
            },
            {
                if (prefs.labAllowMirakurunDual == "OFF") {
                    controller.activeDialog = SettingDialogState.ConfirmClear(
                        context.getString(R.string.setting_text_fd39b16917e8),
                        context.getString(R.string.setting_text_e958c25bf687),
                        confirmButtonText = context.getString(R.string.setting_text_3a2bb8c35fca),
                    ) {
                        scope.launch {
                            repository.saveString(SettingsRepository.LAB_ALLOW_MIRAKURUN_DUAL, "ON")
                        }
                    }
                } else {
                    scope.launch {
                        repository.saveString(SettingsRepository.LAB_ALLOW_MIRAKURUN_DUAL, "OFF")
                    }
                }
            },
            onClick = { controller.recordRestoreTarget(it, SettingsCategory.PLAYBACK) },
            smbTitleMode = smbTitleMode,
            smbTitleModeR = smbTitleModeR,
            onSmbTitleMode = {
                controller.activeDialog = SettingDialogState.Selection(
                    context.getString(R.string.setting_text_7a8f841c37b5),
                    listOf(
                        context.getString(R.string.setting_text_057e5fccf501) to "FRIENDLY",
                        context.getString(R.string.setting_text_5fbd722132bf) to "RAW",
                    ),
                    smbTitleMode,
                ) {
                    scope.launch {
                        repository.saveString(SettingsRepository.SMB_TITLE_MODE, it)
                    }
                }
            },
            smbSubtitleEnabled = smbSubtitleEnabled,
            smbSubtitleEnabledR = smbSubtitleEnabledR,
            onSmbSubtitleEnabled = {
                scope.launch {
                    repository.saveString(
                        SettingsRepository.SMB_SUBTITLE_ENABLED,
                        if (smbSubtitleEnabled == "ON") "OFF" else "ON",
                    )
                }
            },
            smbSubtitleStyle = smbSubtitleStyle,
            smbSubtitleStyleR = smbSubtitleStyleR,
            onSmbSubtitleStyle = {
                controller.activeDialog = SettingDialogState.Selection(
                    context.getString(R.string.setting_text_83286de850a1),
                    com.beeregg2001.komorebi.ui.video.smb.subtitle.SmbSubtitleStyle.entries.map { context.getString(it.label) to it.key },
                    smbSubtitleStyle,
                ) {
                    scope.launch {
                        repository.saveString(SettingsRepository.SMB_SUBTITLE_STYLE, it)
                    }
                }
            },
            smbSubtitleSize = smbSubtitleSize,
            smbSubtitleSizeR = smbSubtitleSizeR,
            onSmbSubtitleSize = {
                controller.activeDialog = SettingDialogState.Selection(
                    context.getString(R.string.setting_text_c419436b2cf1),
                    com.beeregg2001.komorebi.ui.video.smb.subtitle.SmbSubtitleSize.entries.map { context.getString(it.label) to it.key },
                    smbSubtitleSize,
                ) {
                    scope.launch {
                        repository.saveString(SettingsRepository.SMB_SUBTITLE_SIZE, it)
                    }
                }
            },
        )
        }

        SettingsCategory.DATA_BROADCASTING -> DataBroadcastingSettingsContent(
            settings = prefs.dataBroadcasting,
            itemRs = focusRequesters.itemRequesters(SettingsCategory.DATA_BROADCASTING),
            sidebarR = focusRequesters.categoryRequester(SettingsCategory.DATA_BROADCASTING),
            onEditZipcode = {
                controller.activeDialog = SettingDialogState.Input(
                    title = context.getString(R.string.setting_text_405157707c21),
                    initialValue = prefs.dataBroadcasting.formattedZipcode,
                ) { raw ->
                    val normalized = DataBroadcastingSettings.normalizeZipcode(raw)
                    if (normalized == null) {
                        showToast(context.getString(R.string.setting_text_5eed7152209d))
                    } else {
                        scope.launch {
                            repository.setDataBroadcastingZipcode(normalized)
                            showToast(context.getString(if (normalized.isEmpty()) R.string.setting_postcode_cleared else R.string.setting_postcode_saved))
                        }
                    }
                }
            },
            onEditPrefecture = {
                controller.activeDialog = SettingDialogState.Selection(
                    title = context.getString(R.string.setting_text_e600d2c0226d),
                    options = DataBroadcastingPrefectures.selectionOptions(context),
                    current = prefs.dataBroadcasting.prefectureCode?.toString()
                        ?: DataBroadcastingPrefectures.UNSET_PREFERENCE_VALUE,
                ) { selected ->
                    scope.launch {
                        repository.setDataBroadcastingPrefectureCode(selected.toIntOrNull())
                    }
                }
            },
            onToggleAllowExternalNetwork = {
                val next = !prefs.dataBroadcasting.allowExternalNetwork
                scope.launch {
                    repository.setDataBroadcastingAllowExternalNetwork(next)
                }
            },
            onEditVirtualRemoteMode = {
                controller.activeDialog = SettingDialogState.Selection(
                    title = context.getString(R.string.setting_text_499d27d1f0b5),
                    options = DataBroadcastingVirtualRemoteMode.entries.map { context.getString(it.label) to it.preferenceValue },
                    current = prefs.dataBroadcasting.virtualRemoteMode.preferenceValue,
                ) { selected ->
                    scope.launch {
                        repository.setDataBroadcastingVirtualRemoteMode(
                            DataBroadcastingVirtualRemoteMode.fromPreference(selected)
                        )
                    }
                }
            },
            onTogglePreloadB24 = {
                val next = !prefs.dataBroadcasting.preloadB24InBackground
                scope.launch {
                    repository.setDataBroadcastingPreloadB24(next)
                }
            },
            onResetStorage = {
                controller.activeDialog = SettingDialogState.ConfirmClear(
                    title = context.getString(R.string.setting_text_cc74ac2cd625),
                    message = context.getString(R.string.setting_text_26bbfef1fddf),
                ) {
                    runCatching {
                        WebStorage.getInstance().deleteOrigin("https://appassets.androidplatform.net")
                    }
                    showToast(context.getString(R.string.setting_text_d2e6000051fb))
                }
            },
            onClick = { controller.recordRestoreTarget(it, SettingsCategory.DATA_BROADCASTING) },
        )

        SettingsCategory.DISPLAY -> {
            val appearanceFirstR = remember { FocusRequester() }
            val homeSectionCount = com.beeregg2001.komorebi.data.HomeSection.entries.count {
                prefs.homeSectionVisibility.isEnabled(it)
            }
            val displaySidebarR = focusRequesters.categoryRequester(SettingsCategory.DISPLAY)
            DisplayHubSettingsContent(
                firstRowR = focusRequesters.itemRequesters(SettingsCategory.DISPLAY)[0],
                appearanceFirstR = appearanceFirstR,
                sidebarR = displaySidebarR,
                scrollState = mainScrollState,
                isDialogOpen = controller.isDialogOpen,
                appearanceSummary = context.getString(R.string.setting_appearance_summary, prefs.timeFormat, if (screensaverEnabled) "ON" else "OFF"),
                homeSummary = context.getString(R.string.setting_text_eee516a927c2 , homeSectionCount, com.beeregg2001.komorebi.data.HomeSection.entries.size),
                launcherSummary = if (prefs.hideAppsTab) context.getString(R.string.setting_apps_hidden) else context.getString(R.string.setting_columns, prefs.launcherAppColumns),
                epgSummary = context.getString(R.string.setting_text_e8d18b72856c , prefs.epgColumnCount, prefs.epgVisibleHours),
                recordingSummary = context.getString(R.string.setting_recording_summary, context.getString(if (prefs.defaultRecordListView == "GRID") R.string.setting_grid else R.string.setting_list), prefs.postRecordingBatchList.size),
                onClick = { controller.recordRestoreTarget(it, SettingsCategory.DISPLAY) },
                appearanceContent = { backR, _ ->
                    DisplaySettingsContent(
                        isLightTheme || prefs.currentThemeName == "KOMOREBI_DAY" || prefs.currentThemeName == "KYLE_DAY",
                        themeSeason,
                        prefs,
                        appearanceFirstR,
                        backR,
                        focusRequesters.itemRequesters(SettingsCategory.DISPLAY)[1],
                        focusRequesters.itemRequesters(SettingsCategory.DISPLAY)[2],
                        focusRequesters.itemRequesters(SettingsCategory.DISPLAY)[3],
                        displaySidebarR,
                        {
                            controller.activeDialog = SettingDialogState.Selection(
                                context.getString(R.string.appstrings_settings_item_base_theme),
                                listOf(
                                    context.getString(R.string.appstrings_settings_value_theme_dark) to "DARK",
                                    context.getString(R.string.appstrings_settings_value_theme_light) to "LIGHT",
                                    context.getString(R.string.setting_text_e45e4c9b21c1) to "TIME_LINKED",
                                ),
                                if (prefs.currentThemeName.startsWith("KOMOREBI") ||
                                    prefs.currentThemeName.startsWith("KYLE")
                                ) {
                                    "TIME_LINKED"
                                } else if (isLightTheme) {
                                    "LIGHT"
                                } else {
                                    "DARK"
                                },
                            ) {
                                val nt = when (it) {
                                    "TIME_LINKED" -> "KOMOREBI"
                                    "DARK" -> getThemeFromModeAndSeason(true, "DEFAULT")
                                    "LIGHT" -> getThemeFromModeAndSeason(false, "DEFAULT")
                                    else -> "MONOTONE"
                                }
                                scope.launch {
                                    repository.saveString(
                                        SettingsRepository.APP_THEME,
                                        nt,
                                    )
                                }
                            }
                        },
                        {
                            controller.activeDialog = SettingDialogState.Selection(
                                context.getString(R.string.appstrings_settings_item_theme_color),
                                if (prefs.currentThemeName.startsWith("KOMOREBI") ||
                                    prefs.currentThemeName.startsWith("KYLE")
                                ) {
                                    listOf(
                                        context.getString(R.string.setting_text_ac0833420a87) to "KOMOREBI",
                                        context.getString(R.string.setting_text_9f9cb37af5f3) to "KYLE",
                                    )
                                } else {
                                    listOf(
                                        context.getString(R.string.appstrings_settings_value_season_default) to "DEFAULT",
                                        context.getString(R.string.appstrings_settings_value_season_spring) to "SPRING",
                                        context.getString(R.string.appstrings_settings_value_season_summer) to "SUMMER",
                                        context.getString(R.string.appstrings_settings_value_season_autumn) to "AUTUMN",
                                        context.getString(R.string.appstrings_settings_value_season_winter) to "WINTER",
                                        context.getString(R.string.appstrings_settings_value_season_blue) to "BLUE",
                                    )
                                },
                                themeSeason,
                            ) {
                                scope.launch {
                                    repository.saveString(
                                        SettingsRepository.APP_THEME,
                                        if (it == "KOMOREBI" || it == "KYLE") {
                                            it
                                        } else {
                                            getThemeFromModeAndSeason(!isLightTheme, it)
                                        },
                                    )
                                }
                            }
                        },
                        {
                            controller.activeDialog = SettingDialogState.Selection(
                                context.getString(R.string.setting_text_9a9524297949),
                                timeFormatOptions(context),
                                prefs.timeFormat,
                            ) { viewModel.updateTimeFormat(it) }
                        },
                        { viewModel.toggleHideSubChannels() },
                        screensaverEnabled,
                        screensaverTimeout,
                        screensaverPlayerTimeout,
                        screensaverPlayerStyle,
                        playerEndSleepMinutes,
                        screensaverInterval,
                        screensaverTransition,
                        screensaverImageCount,
                        focusRequesters.itemRequesters(SettingsCategory.DISPLAY)[4],
                        focusRequesters.itemRequesters(SettingsCategory.DISPLAY)[5],
                        focusRequesters.itemRequesters(SettingsCategory.DISPLAY)[6],
                        focusRequesters.itemRequesters(SettingsCategory.DISPLAY)[7],
                        focusRequesters.itemRequesters(SettingsCategory.DISPLAY)[8],
                        focusRequesters.itemRequesters(SettingsCategory.DISPLAY)[9],
                        focusRequesters.itemRequesters(SettingsCategory.DISPLAY)[10],
                        focusRequesters.itemRequesters(SettingsCategory.DISPLAY)[11],
                        focusRequesters.itemRequesters(SettingsCategory.DISPLAY)[12],
                        { viewModel.setScreensaverEnabled(!screensaverEnabled) },
                        { viewModel.setScreensaverTimeoutMinutes(when (screensaverTimeout) { 1 -> 2; 2 -> 5; 5 -> 10; 10 -> 15; else -> 1 }) },
                        { viewModel.setScreensaverPlayerTimeoutMinutes(when (screensaverPlayerTimeout) { 1 -> 2; 2 -> 5; 5 -> 10; 10 -> 15; else -> 1 }) },
                        { viewModel.setScreensaverPlayerStyle(if (screensaverPlayerStyle == "PLAYER") "SLIDESHOW" else "PLAYER") },
                        { viewModel.setPlayerEndSleepMinutes(when (playerEndSleepMinutes) { 0 -> 15; 15 -> 30; 30 -> 60; 60 -> 120; else -> 0 }) },
                        { viewModel.setScreensaverIntervalSeconds(when (screensaverInterval) { 5 -> 15; 15 -> 30; 30 -> 60; else -> 5 }) },
                        { viewModel.setScreensaverTransition(when (screensaverTransition) { "FADE" -> "SLIDE"; "SLIDE" -> "NONE"; else -> "FADE" }) },
                        { controller.showInternalImagePicker = true },
                        { controller.screensaverPreview = true },
                        onClick = { controller.recordRestoreTarget(it, SettingsCategory.DISPLAY) },
                        screensaverPlayerPreviewR = focusRequesters.screensaverPlayerPreviewRequester,
                        onPreviewScreensaverPlayer = { controller.screensaverPlayerPreview = true },
                        screensaverShowUpcoming = screensaverShowUpcoming,
                        screensaverUpcomingR = focusRequesters.screensaverUpcomingRequester,
                        onToggleScreensaverUpcoming = { viewModel.setScreensaverShowUpcoming(!screensaverShowUpcoming) },
                        screensaverGalleryR = focusRequesters.screensaverGalleryRequester,
                        onShowScreensaverGallery = { controller.showScreensaverGallery = true },
                        playerClockModeR = focusRequesters.playerClockModeRequester,
                        onEditPlayerClockMode = {
                            controller.activeDialog = SettingDialogState.Selection(
                                context.getString(R.string.setting_text_0ff461ab9eda),
                                PlayerClockMode.entries.map { it.label to it.name },
                                prefs.playerClockMode.name,
                            ) { viewModel.updatePlayerClockMode(it) }
                        },
                        liveProgramTransitionR = focusRequesters.liveProgramTransitionRequester,
                        onToggleLiveProgramTransition = { viewModel.toggleShowLiveProgramTransitionTitle() },
                        screensaverWebUploadR = focusRequesters.screensaverWebUploadRequester,
                        onOpenScreensaverWebUpload = {
                            controller.activeDialog = SettingDialogState.ScreensaverWebSetup
                        },
                        screensaverSleepMinutes = screensaverSleepMinutes,
                        onCycleScreensaverSleep = {
                            viewModel.setScreensaverSleepMinutes(
                                when (screensaverSleepMinutes) {
                                    0 -> 10
                                    10 -> 15
                                    15 -> 30
                                    30 -> 60
                                    60 -> 120
                                    else -> 0
                                }
                            )
                        },
                        noSignalAllowSleep = noSignalAllowSleep,
                        onToggleNoSignalAllowSleep = {
                            viewModel.setNoSignalAllowSleep(!noSignalAllowSleep)
                        },
                    )
                },
                homeContent = { _, _ ->
                    HomeDisplaySettingsContent(
                        prefs.pickupGenre,
                        prefs.pickupTime,
                        prefs.excludePaid,
                        prefs.backendType != "TIF",
                        focusRequesters.homeRequesters[0],
                        focusRequesters.homeRequesters[1],
                        focusRequesters.homeRequesters[2],
                        displaySidebarR,
                        {
                            controller.activeDialog = SettingDialogState.Selection(
                                context.getString(R.string.appstrings_dialog_pickup_genre_title),
                                listOf(
                                    context.getString(R.string.setting_text_70092af8e575) to "アニメ",
                                    context.getString(R.string.setting_text_675d287d3ed0) to "映画",
                                    context.getString(R.string.setting_text_77bf3dd73ea1) to "ドラマ",
                                    context.getString(R.string.setting_text_fa5e8912c738) to "スポーツ",
                                    context.getString(R.string.setting_text_6376c974631e) to "音楽",
                                    context.getString(R.string.setting_text_45fc824c66cf) to "バラエティ",
                                    context.getString(R.string.setting_text_d1487118cf8b) to "ドキュメンタリー",
                                ),
                                prefs.pickupGenre,
                            ) {
                                scope.launch {
                                    repository.saveString(
                                        SettingsRepository.HOME_PICKUP_GENRE,
                                        it,
                                    )
                                }
                            }
                        },
                        {
                            controller.activeDialog = SettingDialogState.Selection(
                                context.getString(R.string.appstrings_dialog_pickup_time_title),
                                listOf(
                                    context.getString(R.string.setting_text_9a0688084617) to "自動",
                                    context.getString(R.string.setting_text_695aad811ab9) to "朝",
                                    context.getString(R.string.setting_text_56c5ea57375b) to "昼",
                                    context.getString(R.string.setting_text_2d8f0e9d136d) to "夜",
                                ),
                                prefs.pickupTime,
                            ) {
                                scope.launch {
                                    repository.saveString(
                                        SettingsRepository.HOME_PICKUP_TIME,
                                        it,
                                    )
                                }
                            }
                        },
                        {
                            scope.launch {
                                repository.saveString(
                                    SettingsRepository.EXCLUDE_PAID_BROADCASTS,
                                    if (prefs.excludePaid == "ON") "OFF" else "ON",
                                )
                            }
                        },
                        sectionVisibility = prefs.homeSectionVisibility,
                        sectionRs = focusRequesters.homeRequesters.drop(3),
                        onToggleSection = { section ->
                            scope.launch {
                                repository.setHomeSectionEnabled(
                                    section,
                                    !prefs.homeSectionVisibility.isEnabled(section),
                                )
                            }
                        },
                    ) { controller.recordRestoreTarget(it, SettingsCategory.DISPLAY) }
                },
                launcherContent = { _, _ ->
                    LauncherSettingsContent(
                        showAppsTab = !prefs.hideAppsTab,
                        appColumns = prefs.launcherAppColumns,
                        showAppLabels = !prefs.hideLauncherAppLabels,
                        uiSoundEffectsMode = prefs.uiSoundEffectsMode,
                        focusScrollMode = prefs.focusScrollMode,
                        environment = homeEnvironment,
                        isDefaultHome = isDefaultHome,
                        itemRs = focusRequesters.launcherRequesters,
                        sidebarR = displaySidebarR,
                        onToggleAppsTab = { viewModel.toggleHideAppsTab() },
                        onEditColumns = {
                            controller.activeDialog = SettingDialogState.Selection(
                                context.getString(R.string.appstrings_settings_item_launcher_app_columns),
                                listOf(
                                    context.getString(R.string.appstrings_settings_value_launcher_columns_auto) to "AUTO",
                                    context.getString(R.string.setting_text_904f39d17246) to "4",
                                    context.getString(R.string.setting_text_1d38b523889a) to "5",
                                    context.getString(R.string.setting_text_cf15286fe694) to "6",
                                    context.getString(R.string.setting_text_0409695223c1) to "7",
                                    context.getString(R.string.setting_text_f6edebaba3fc) to "8",
                                ),
                                prefs.launcherAppColumns,
                            ) { viewModel.updateLauncherAppColumns(it) }
                        },
                        onToggleAppLabels = {
                            scope.launch {
                                repository.saveBoolean(
                                    SettingsRepository.HIDE_LAUNCHER_APP_LABELS,
                                    !prefs.hideLauncherAppLabels,
                                )
                            }
                        },
                        onEditUiSoundEffectsMode = {
                            controller.activeDialog = SettingDialogState.Selection(
                                context.getString(R.string.setting_text_72eaf9a5311f),
                                com.beeregg2001.komorebi.common.UiSoundEffectMode.entries.map {
                                    it.label to it.name
                                },
                                prefs.uiSoundEffectsMode.name,
                            ) { selected ->
                                viewModel.updateUiSoundEffectsMode(
                                    com.beeregg2001.komorebi.common.UiSoundEffectMode.fromPreference(selected)
                                )
                            }
                        },
                        onEditFocusScrollMode = {
                            controller.activeDialog = SettingDialogState.Selection(
                                context.getString(R.string.setting_text_308e24f45c96),
                                com.beeregg2001.komorebi.data.FocusScrollMode.entries.map {
                                    it.label to it.name
                                },
                                prefs.focusScrollMode.name,
                            ) { selected ->
                                viewModel.updateFocusScrollMode(
                                    com.beeregg2001.komorebi.data.FocusScrollMode.fromPreference(selected)
                                )
                            }
                        },
                        onOpenDefaultHomeGuide = {
                            onRefreshDefaultHome()
                            controller.activeDialog = SettingDialogState.DefaultHomeGuide
                        },
                        onClick = { controller.recordRestoreTarget(it, SettingsCategory.DISPLAY) },
                    )
                },
                epgContent = { _, _ ->
                    EpgSettingsContent(
                        pref = prefs,
                        onEditColumn = {
                            controller.activeDialog = SettingDialogState.Selection(
                                context.getString(R.string.setting_text_560ae270de04),
                                listOf(
                                    context.getString(R.string.setting_text_f8eb0f8adddf) to "5",
                                    context.getString(R.string.setting_text_d694d4fe166d) to "7",
                                    context.getString(R.string.setting_text_a0b105d2c459) to "9",
                                    context.getString(R.string.setting_text_a35475c9b6b5) to "11",
                                ),
                                prefs.epgColumnCount,
                            ) { viewModel.updateEpgColumnCount(it) }
                        },
                        onEditHour = {
                            controller.activeDialog = SettingDialogState.Selection(
                                context.getString(R.string.setting_text_bffbaa045d66),
                                listOf(
                                    context.getString(R.string.setting_text_9cb27595f206) to "4",
                                    context.getString(R.string.setting_text_1ea44ef154f0) to "6",
                                    context.getString(R.string.setting_text_6e445fc893b1) to "8",
                                    context.getString(R.string.setting_text_fb7183a24403) to "12",
                                ),
                                prefs.epgVisibleHours,
                            ) { viewModel.updateEpgVisibleHours(it) }
                        },
                        onEditFontSize = {
                            controller.activeDialog = SettingDialogState.Selection(
                                context.getString(R.string.setting_text_2514ecd6e9d8),
                                listOf(
                                    "80%" to "0.8",
                                    "90%" to "0.9",
                                    context.getString(R.string.setting_text_1f95ca52b699) to "1.0",
                                    "110%" to "1.1",
                                    "120%" to "1.2",
                                ),
                                prefs.epgFontSizeScale,
                            ) { viewModel.updateEpgFontSizeScale(it) }
                        },
                        colR = focusRequesters.epgRequesters[0],
                        hourR = focusRequesters.epgRequesters[1],
                        fontR = focusRequesters.epgRequesters[2],
                        sidebarR = displaySidebarR,
                        onClick = { controller.recordRestoreTarget(it, SettingsCategory.DISPLAY) },
                    )
                },
                recordingContent = { _, _ ->
                    RecordingSettingsContent(
                        prefs.defaultRecordListView,
                        {
                            controller.activeDialog = SettingDialogState.Selection(
                                context.getString(R.string.appstrings_settings_item_default_record_view),
                                listOf(
                                    context.getString(R.string.appstrings_settings_value_view_list) to "LIST",
                                    context.getString(R.string.appstrings_settings_value_view_grid) to "GRID",
                                ),
                                prefs.defaultRecordListView,
                            ) {
                                scope.launch {
                                    repository.saveString(
                                        SettingsRepository.DEFAULT_RECORD_LIST_VIEW,
                                        it,
                                    )
                                }
                            }
                        },
                        prefs.postRecordingBatchList,
                        {
                            controller.activeDialog = SettingDialogState.BatchInput { n, p ->
                                viewModel.addPostRecordingBatch(n, p)
                            }
                        },
                        { b ->
                            controller.activeDialog = SettingDialogState.ConfirmClear(
                                context.getString(R.string.setting_text_0513a26b84b3),
                                context.getString(R.string.setting_text_3df142eabe32 , b.name),
                            ) { viewModel.deletePostRecordingBatch(b) }
                        },
                        focusRequesters.recordingRequesters[0],
                        focusRequesters.recordingRequesters[1],
                        batchItemRs,
                        displaySidebarR,
                    ) { controller.recordRestoreTarget(it, SettingsCategory.DISPLAY) }
                },
            )
        }

        SettingsCategory.COMMENT -> CommentSettingsContent(
            prefs.commentDefaultDisplay,
            prefs.commentSpeed,
            prefs.commentFontSize,
            prefs.commentOpacity,
            prefs.commentMaxLines,
            prefs.subtitleCommentLayer,
            prefs.commentEngine,
            openCommentLayerDialog,
            openCommentEngineDialog,
            { t, v ->
                controller.activeDialog = SettingDialogState.Input(t, v) {
                    scope.launch {
                        repository.saveString(
                            when (t) {
                                context.getString(R.string.appstrings_settings_input_comment_speed) -> SettingsRepository.COMMENT_SPEED
                                context.getString(R.string.appstrings_settings_input_comment_size) -> SettingsRepository.COMMENT_FONT_SIZE
                                context.getString(R.string.appstrings_settings_input_comment_opacity) -> SettingsRepository.COMMENT_OPACITY
                                else -> SettingsRepository.COMMENT_MAX_LINES
                            },
                            it,
                        )
                    }
                }
            },
            {
                scope.launch {
                    repository.saveString(
                        SettingsRepository.COMMENT_DEFAULT_DISPLAY,
                        if (prefs.commentDefaultDisplay == "ON") "OFF" else "ON",
                    )
                }
            },
            focusRequesters.itemRequesters(SettingsCategory.COMMENT)[CommentItemIndex.DEFAULT_DISPLAY],
            focusRequesters.itemRequesters(SettingsCategory.COMMENT)[CommentItemIndex.SPEED],
            focusRequesters.itemRequesters(SettingsCategory.COMMENT)[CommentItemIndex.FONT_SIZE],
            focusRequesters.itemRequesters(SettingsCategory.COMMENT)[CommentItemIndex.OPACITY],
            focusRequesters.itemRequesters(SettingsCategory.COMMENT)[CommentItemIndex.MAX_LINES],
            focusRequesters.itemRequesters(SettingsCategory.COMMENT)[CommentItemIndex.LAYER_ORDER],
            focusRequesters.itemRequesters(SettingsCategory.COMMENT)[CommentItemIndex.COMMENT_ENGINE],
            focusRequesters.categoryRequester(SettingsCategory.COMMENT),
        ) { controller.recordRestoreTarget(it, SettingsCategory.COMMENT) }

        SettingsCategory.CACHE -> CacheManagementContent(
            onClearAll = {
                controller.activeDialog = SettingDialogState.ConfirmClear(
                    context.getString(R.string.setting_text_b0d7c61e0e13),
                    context.getString(R.string.setting_text_65015730ade8),
                ) {
                    viewModel.clearAllCache()
                    showToast(context.getString(R.string.setting_text_6c6545c03b8e))
                }
            },
            onClearChannelLogo = {
                controller.activeDialog = SettingDialogState.ConfirmClear(
                    context.getString(R.string.setting_text_4bebe0ede09e),
                    context.getString(R.string.setting_text_8d8f6b2bc9a0),
                ) {
                    viewModel.clearChannelLogoCache()
                    showToast(context.getString(R.string.setting_text_4956400650dd))
                }
            },
            onClearThumbnail = {
                controller.activeDialog = SettingDialogState.ConfirmClear(
                    context.getString(R.string.setting_text_09de606804a9),
                    context.getString(R.string.setting_text_ce915537de5d),
                ) {
                    viewModel.clearThumbnailCache()
                    showToast(context.getString(R.string.setting_text_6f128ea22ec9))
                }
            },
            onClearEpg = {
                controller.activeDialog = SettingDialogState.ConfirmClear(
                    context.getString(R.string.setting_text_b9e497452384),
                    context.getString(R.string.setting_text_01ad8cec24ed),
                ) {
                    viewModel.clearEpgCache()
                    showToast(context.getString(R.string.setting_text_b3c995917acb))
                }
            },
            onClearRecording = {
                controller.activeDialog = SettingDialogState.ConfirmClear(
                    context.getString(R.string.setting_text_7245ad26a5ba),
                    context.getString(R.string.setting_text_868b24ae87d3),
                ) {
                    viewModel.triggerFullSync()
                    showToast(context.getString(R.string.setting_text_2945c935750f))
                }
            },
            // 履歴の削除はキャッシュ一括削除とは独立。グローバル削除では消さない。
            onClearChannelHistory = {
                controller.activeDialog = SettingDialogState.ConfirmClear(
                    context.getString(R.string.appstrings_dialog_clear_history_title),
                    context.getString(R.string.appstrings_dialog_clear_channel_history_msg),
                ) { onClearLastChannel() }
            },
            onClearWatchHistory = {
                val loggedIn = viewModel.honomiSession.value != null
                controller.activeDialog = SettingDialogState.ClearWatchHistory(
                    isHonomiLoggedIn = loggedIn,
                    onClearLocalOnly = { onClearWatchHistory(false) },
                    onClearLocalAndCloud = { onClearWatchHistory(true) },
                )
            },
            allR = focusRequesters.itemRequesters(SettingsCategory.CACHE)[0],
            logoR = focusRequesters.itemRequesters(SettingsCategory.CACHE)[1],
            thumbR = focusRequesters.itemRequesters(SettingsCategory.CACHE)[2],
            epgR = focusRequesters.itemRequesters(SettingsCategory.CACHE)[3],
            recordingR = focusRequesters.itemRequesters(SettingsCategory.CACHE)[4],
            channelHistoryR = focusRequesters.itemRequesters(SettingsCategory.CACHE)[5],
            watchHistoryR = focusRequesters.itemRequesters(SettingsCategory.CACHE)[6],
            sidebarR = focusRequesters.categoryRequester(SettingsCategory.CACHE),
        ) { controller.recordRestoreTarget(it, SettingsCategory.CACHE) }

        SettingsCategory.APP_INFO -> AppInfoContent(
            receiveBetaUpdates = receiveBetaUpdates,
            debugMenuEnabled = debugMenuEnabled,
            updateState = viewModel.updateState.collectAsState().value,
            onToggleBetaUpdates = { enabled ->
                scope.launch {
                    repository.saveBoolean(SettingsRepository.RECEIVE_BETA_UPDATES, enabled)
                }
            },
            onUnlockDebugMenu = {
                scope.launch { repository.saveDebugMenuEnabled(true) }
            },
            onCheckUpdates = viewModel::checkForUpdates,
            onScrollToTop = { scope.launch { mainScrollState.animateScrollTo(0) } },
            onShowProject = {
                controller.activeDialog = SettingDialogState.LinkQr(
                    context.getString(R.string.appstrings_dialog_link_title),
                    AppStrings.PROJECT_GITHUB_URL,
                )
            },
            onShowLicenses = { controller.activeDialog = SettingDialogState.Licenses },
            onCapabilities = { controller.activeDialog = SettingDialogState.DeviceCapabilities },
            onOpenWhatsNew = onOpenWhatsNew,
            onRestartApp = {
                controller.activeDialog = SettingDialogState.ConfirmClear(
                    title = context.getString(R.string.appstrings_dialog_restart_app_title),
                    message = context.getString(R.string.appstrings_dialog_restart_app_msg),
                    confirmButtonText = context.getString(R.string.appstrings_button_restart),
                    confirmRole = DialogActionRole.Primary,
                ) {
                    AppRestart.restart(context)
                }
            },
            capabilityR = focusRequesters.itemRequesters(SettingsCategory.APP_INFO)[AppInfoItemIndex.DEVICE_CAPABILITIES],
            versionR = focusRequesters.itemRequesters(SettingsCategory.APP_INFO)[AppInfoItemIndex.VERSION],
            whatsNewR = focusRequesters.itemRequesters(SettingsCategory.APP_INFO)[AppInfoItemIndex.WHATS_NEW],
            betaR = focusRequesters.itemRequesters(SettingsCategory.APP_INFO)[AppInfoItemIndex.BETA_UPDATES],
            checkR = focusRequesters.itemRequesters(SettingsCategory.APP_INFO)[AppInfoItemIndex.CHECK_UPDATES],
            projectR = focusRequesters.itemRequesters(SettingsCategory.APP_INFO)[AppInfoItemIndex.PROJECT_GITHUB],
            licR = focusRequesters.itemRequesters(SettingsCategory.APP_INFO)[AppInfoItemIndex.OSS_LICENSES],
            restartR = focusRequesters.itemRequesters(SettingsCategory.APP_INFO)[AppInfoItemIndex.RESTART_APP],
            sidebarR = focusRequesters.categoryRequester(SettingsCategory.APP_INFO),
        ) { controller.recordRestoreTarget(it, SettingsCategory.APP_INFO) }

        SettingsCategory.DEBUG -> DebugSettingsContent(
            playerDrmEnabled = playerDrmEnabled,
            onTogglePlayerDrm = { enabled ->
                scope.launch { repository.savePlayerDrmEnabled(enabled) }
            },
            drmR = focusRequesters.itemRequesters(SettingsCategory.DEBUG)[DebugItemIndex.PLAYER_DRM],
            sidebarR = focusRequesters.categoryRequester(SettingsCategory.DEBUG),
            onScrollToTop = { scope.launch { mainScrollState.animateScrollTo(0) } },
        ) { controller.recordRestoreTarget(it, SettingsCategory.DEBUG) }
    }
}
