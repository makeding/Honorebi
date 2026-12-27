@file:OptIn(ExperimentalComposeUiApi::class, ExperimentalTvMaterial3Api::class)

package com.beeregg2001.komorebi.ui.setting

import android.webkit.WebStorage
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.platform.LocalContext
import androidx.tv.material3.ExperimentalTvMaterial3Api
import com.beeregg2001.komorebi.R
import com.beeregg2001.komorebi.data.DataBroadcastingPrefectures
import com.beeregg2001.komorebi.data.DataBroadcastingSettings
import com.beeregg2001.komorebi.data.DataBroadcastingVirtualRemoteMode
import com.beeregg2001.komorebi.data.SettingsRepository
import com.beeregg2001.komorebi.ui.components.LocalShowToast
import kotlinx.coroutines.launch

@Composable
internal fun ColumnScope.DataBroadcastingCategorySection(
    controller: SettingNavigationController,
    prefs: SettingPreferences,
    repository: SettingsRepository,
) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val showToast = LocalShowToast.current
    val focusRequesters = controller.focusRequesters

    DataBroadcastingSettingsContent(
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
                        showToast(
                            context.getString(
                                if (normalized.isEmpty()) R.string.setting_postcode_cleared else R.string.setting_postcode_saved
                            )
                        )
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
}
