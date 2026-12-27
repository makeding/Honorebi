@file:OptIn(ExperimentalComposeUiApi::class, ExperimentalTvMaterial3Api::class)

package com.beeregg2001.komorebi.ui.setting

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.runtime.Composable
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.platform.LocalContext
import androidx.tv.material3.ExperimentalTvMaterial3Api
import com.beeregg2001.komorebi.R
import com.beeregg2001.komorebi.ui.components.LocalShowToast
import com.beeregg2001.komorebi.viewmodel.ProfileViewModel
import com.beeregg2001.komorebi.viewmodel.SettingsViewModel

@Composable
internal fun ColumnScope.CacheCategorySection(
    controller: SettingNavigationController,
    viewModel: SettingsViewModel,
    profileViewModel: ProfileViewModel,
    onClearLastChannel: () -> Unit,
    onClearWatchHistory: (includeCloud: Boolean) -> Unit,
) {
    val context = LocalContext.current
    val showToast = LocalShowToast.current
    val focusRequesters = controller.focusRequesters

    CacheManagementContent(
        onClearAll = {
            controller.activeDialog = SettingDialogState.ConfirmClear(
                context.getString(R.string.setting_text_b0d7c61e0e13),
                context.getString(R.string.setting_text_65015730ade8),
            ) {
                viewModel.clearAllCache()
                profileViewModel.clearAvatarCache()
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
        onClearProfileAvatars = {
            controller.activeDialog = SettingDialogState.ConfirmClear(
                context.getString(R.string.setting_cache_clear_profile_avatar_confirm_title),
                context.getString(R.string.setting_cache_clear_profile_avatar_confirm_msg),
            ) {
                profileViewModel.clearAvatarCache()
                showToast(context.getString(R.string.setting_cache_clear_profile_avatar_done))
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
        profileAvatarR = focusRequesters.itemRequesters(SettingsCategory.CACHE)[7],
        channelHistoryR = focusRequesters.itemRequesters(SettingsCategory.CACHE)[5],
        watchHistoryR = focusRequesters.itemRequesters(SettingsCategory.CACHE)[6],
        sidebarR = focusRequesters.categoryRequester(SettingsCategory.CACHE),
    ) { controller.recordRestoreTarget(it, SettingsCategory.CACHE) }
}
