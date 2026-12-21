@file:OptIn(ExperimentalComposeUiApi::class)

package com.beeregg2001.komorebi.ui.setting

import com.beeregg2001.komorebi.R
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.SettingsRemote
import androidx.compose.runtime.Composable
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.beeregg2001.komorebi.data.DataBroadcastingSettings
import com.beeregg2001.komorebi.ui.theme.KomorebiTheme

object DataBroadcastingItemIndex {
    const val ZIPCODE = 0
    const val PREFECTURE = 1
    const val ALLOW_EXTERNAL_NETWORK = 2
    const val VIRTUAL_REMOTE_MODE = 3
    const val PRELOAD_B24 = 4
    const val RESET_STORAGE = 5
    const val COUNT = 6
}

@Composable
fun DataBroadcastingSettingsContent(
    settings: DataBroadcastingSettings,
    itemRs: List<FocusRequester>,
    sidebarR: FocusRequester,
    onEditZipcode: () -> Unit,
    onEditPrefecture: () -> Unit,
    onToggleAllowExternalNetwork: () -> Unit,
    onEditVirtualRemoteMode: () -> Unit,
    onTogglePreloadB24: () -> Unit,
    onResetStorage: () -> Unit,
    onClick: (FocusRequester) -> Unit,
) {
    val context = LocalContext.current
    val colors = KomorebiTheme.colors

    fun itemModifier(index: Int): Modifier = Modifier
        .focusRequester(itemRs[index])
        .focusProperties {
            left = sidebarR
            up = if (index > 0) itemRs[index - 1] else FocusRequester.Cancel
            down = if (index < DataBroadcastingItemIndex.COUNT - 1) itemRs[index + 1] else FocusRequester.Cancel
        }

    @Composable
    fun SectionNote(text: String) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            fontSize = 13.sp,
            color = colors.textSecondary,
            modifier = Modifier.padding(horizontal = 16.dp),
        )
    }

    Column(verticalArrangement = Arrangement.spacedBy(24.dp)) {
        Text(
            text = stringResource(R.string.appstrings_settings_category_data_broadcasting),
            style = MaterialTheme.typography.headlineMedium,
            color = colors.textPrimary,
            fontWeight = FontWeight.Bold,
        )

        SettingsSection(stringResource(R.string.setting_text_0098314f5d83)) {
            SettingItem(
                title = stringResource(R.string.setting_text_ab60dbf02869),
                value = settings.displayZipcode(context),
                icon = Icons.Default.LocationOn,
                modifier = itemModifier(DataBroadcastingItemIndex.ZIPCODE),
                onClick = {
                    onClick(itemRs[DataBroadcastingItemIndex.ZIPCODE])
                    onEditZipcode()
                },
            )
            SettingItem(
                title = stringResource(R.string.setting_text_e600d2c0226d),
                value = settings.displayPrefecture(context),
                icon = Icons.Default.Map,
                modifier = itemModifier(DataBroadcastingItemIndex.PREFECTURE),
                onClick = {
                    onClick(itemRs[DataBroadcastingItemIndex.PREFECTURE])
                    onEditPrefecture()
                },
            )
            SectionNote(stringResource(R.string.setting_text_a19e22d68ae5))
        }

        SettingsSection(stringResource(R.string.setting_text_ef5981a8c5d2)) {
            SettingItem(
                title = stringResource(R.string.setting_text_ae6bd8cf7287),
                value = if (settings.allowExternalNetwork) "ON" else "OFF",
                icon = Icons.Default.Public,
                modifier = itemModifier(DataBroadcastingItemIndex.ALLOW_EXTERNAL_NETWORK),
                onClick = {
                    onClick(itemRs[DataBroadcastingItemIndex.ALLOW_EXTERNAL_NETWORK])
                    onToggleAllowExternalNetwork()
                },
            )
            SectionNote(stringResource(R.string.setting_text_7b288bff8deb))
        }

        SettingsSection(stringResource(R.string.setting_text_1554e0288c4f)) {
            SettingItem(
                title = stringResource(R.string.setting_text_499d27d1f0b5),
                value = context.getString(settings.virtualRemoteMode.label),
                icon = Icons.Default.SettingsRemote,
                modifier = itemModifier(DataBroadcastingItemIndex.VIRTUAL_REMOTE_MODE),
                onClick = {
                    onClick(itemRs[DataBroadcastingItemIndex.VIRTUAL_REMOTE_MODE])
                    onEditVirtualRemoteMode()
                },
            )
            SettingItem(
                title = stringResource(R.string.setting_text_1f69b17a83ea),
                value = if (settings.preloadB24InBackground) "ON" else "OFF",
                icon = Icons.Default.SettingsRemote,
                modifier = itemModifier(DataBroadcastingItemIndex.PRELOAD_B24),
                onClick = {
                    onClick(itemRs[DataBroadcastingItemIndex.PRELOAD_B24])
                    onTogglePreloadB24()
                },
            )
            SectionNote(stringResource(R.string.setting_text_ae119acead75))
        }

        SettingsSection(stringResource(R.string.setting_text_32d986c6e77b)) {
            SettingItem(
                title = stringResource(R.string.setting_text_cc74ac2cd625),
                value = stringResource(R.string.setting_text_eb1a2d429c58),
                icon = Icons.Default.DeleteOutline,
                modifier = itemModifier(DataBroadcastingItemIndex.RESET_STORAGE),
                onClick = {
                    onClick(itemRs[DataBroadcastingItemIndex.RESET_STORAGE])
                    onResetStorage()
                },
            )
            SectionNote(stringResource(R.string.setting_text_4dbe711ab0ec))
        }
    }
}
