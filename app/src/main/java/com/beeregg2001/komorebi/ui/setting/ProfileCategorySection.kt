@file:OptIn(ExperimentalComposeUiApi::class, ExperimentalTvMaterial3Api::class)

package com.beeregg2001.komorebi.ui.setting

import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.runtime.Composable
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.focus.FocusRequester
import androidx.tv.material3.ExperimentalTvMaterial3Api
import com.beeregg2001.komorebi.data.ConnectionSourcePolicy
import com.beeregg2001.komorebi.data.profile.ProfileStartupBehavior
import com.beeregg2001.komorebi.viewmodel.ProfileUiState
import com.beeregg2001.komorebi.viewmodel.ProfileViewModel
import java.io.File

@RequiresApi(Build.VERSION_CODES.O)
@Composable
internal fun ColumnScope.ProfileCategorySection(
    controller: SettingNavigationController,
    prefs: SettingPreferences,
    profileViewModel: ProfileViewModel,
    profileUiState: ProfileUiState,
    profileAvatarFiles: Map<String, File>,
    profileMemberRs: List<FocusRequester>,
    onOpenProfilePicker: () -> Unit,
    onHonomiAccountClick: () -> Unit,
    requireOwnerGuard: (() -> Unit) -> Unit,
) {
    val focusRequesters = controller.focusRequesters
    ProfileSettingsContent(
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
            if (prefs.konomiIp.isBlank() || prefs.konomiIp == ConnectionSourcePolicy.KONOMI_PLACEHOLDER) {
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
        onToggleAllowAddProfileOnPicker = {
            requireOwnerGuard {
                profileViewModel.setAllowAddProfileOnPicker(!profileUiState.registry.isAddProfileOnPickerEnabled)
            }
        },
        onToggleAllowGuestMode = {
            requireOwnerGuard {
                profileViewModel.setAllowGuestMode(!profileUiState.registry.isGuestModeEnabled)
            }
        },
        onAddProfile = {
            if (!profileUiState.registry.isAddProfileOnPickerEnabled) {
                requireOwnerGuard {
                    controller.activeDialog = SettingDialogState.AddProfile
                }
            } else {
                controller.activeDialog = SettingDialogState.AddProfile
            }
        },
    )
}
