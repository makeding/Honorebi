@file:OptIn(ExperimentalComposeUiApi::class, ExperimentalTvMaterial3Api::class)

package com.beeregg2001.komorebi.ui.setting

import moe.huggy.honorebi.viewmodel.SettingsActions
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.tv.material3.ExperimentalTvMaterial3Api
import kotlinx.coroutines.launch

@Composable
internal fun ColumnScope.DebugCategorySection(
    controller: SettingNavigationController,
    actions: SettingsActions,
    mainScrollState: ScrollState,
    playerDrmEnabled: Boolean,
) {
    val scope = rememberCoroutineScope()
    val focusRequesters = controller.focusRequesters

    DebugSettingsContent(
        playerDrmEnabled = playerDrmEnabled,
        onTogglePlayerDrm = { enabled ->
            scope.launch { actions.setPlayerDrmEnabled(enabled) }
        },
        drmR = focusRequesters.itemRequesters(SettingsCategory.DEBUG)[DebugItemIndex.PLAYER_DRM],
        sidebarR = focusRequesters.categoryRequester(SettingsCategory.DEBUG),
        onScrollToTop = { scope.launch { mainScrollState.animateScrollTo(0) } },
    ) { controller.recordRestoreTarget(it, SettingsCategory.DEBUG) }
}
