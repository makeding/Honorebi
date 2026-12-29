@file:OptIn(ExperimentalComposeUiApi::class, ExperimentalTvMaterial3Api::class)

package com.beeregg2001.komorebi.ui.setting

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.runtime.Composable
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.platform.LocalContext
import androidx.tv.material3.ExperimentalTvMaterial3Api
import com.beeregg2001.komorebi.R
import com.beeregg2001.komorebi.common.AppStrings
import com.beeregg2001.komorebi.data.SettingsRepository
import com.beeregg2001.komorebi.ui.components.DialogActionRole
import com.beeregg2001.komorebi.util.AppRestart
import com.beeregg2001.komorebi.viewmodel.SettingsViewModel
import kotlinx.coroutines.launch

@Composable
internal fun ColumnScope.AppInfoCategorySection(
    controller: SettingNavigationController,
    repository: SettingsRepository,
    viewModel: SettingsViewModel,
    mainScrollState: ScrollState,
    receiveBetaUpdates: Boolean,
    debugMenuEnabled: Boolean,
    onOpenWhatsNew: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val focusRequesters = controller.focusRequesters

    AppInfoContent(
        receiveBetaUpdates = receiveBetaUpdates,
        debugMenuEnabled = debugMenuEnabled,
        updateState = viewModel.updateState.collectAsStateWithLifecycle().value,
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
}
