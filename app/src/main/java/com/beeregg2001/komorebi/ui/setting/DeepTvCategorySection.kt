@file:OptIn(ExperimentalComposeUiApi::class, ExperimentalTvMaterial3Api::class)

package com.beeregg2001.komorebi.ui.setting

import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.beeregg2001.komorebi.data.remote.CastAccessMode
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.platform.LocalContext
import androidx.tv.material3.ExperimentalTvMaterial3Api
import com.beeregg2001.komorebi.R
import com.beeregg2001.komorebi.ui.components.LocalShowToast
import com.beeregg2001.komorebi.viewmodel.ChannelViewModel
import com.beeregg2001.komorebi.viewmodel.SettingsViewModel
import kotlinx.coroutines.launch

@Composable
internal fun ColumnScope.DeepTvCategorySection(
    controller: SettingNavigationController,
    prefs: SettingPreferences,
    viewModel: SettingsViewModel,
    channelViewModel: ChannelViewModel,
    mainScrollState: ScrollState,
    tifSupported: Boolean,
    pipSupported: Boolean,
    requireOwnerGuard: (() -> Unit) -> Unit,
) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val showToast = LocalShowToast.current
    val focusRequesters = controller.focusRequesters

    val castMode by viewModel.castAccessMode.collectAsStateWithLifecycle(initialValue = CastAccessMode.ACCOUNT)
    val volumeMode by viewModel.remoteVolumeControlMode.collectAsStateWithLifecycle()
    DeepTvIntegrationSettingsContent(
        castMode = castMode,
        onCastModeChange = { scope.launch { viewModel.actions.setCastAccessMode(it) } },
        volumeMode = volumeMode,
        onVolumeModeChange = { scope.launch { viewModel.actions.setRemoteVolumeControlMode(it) } },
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
                scope.launch { viewModel.actions.setTifShowTunerInputs(!prefs.tifShowTunerInputs) }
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
}
