@file:OptIn(ExperimentalComposeUiApi::class, ExperimentalTvMaterial3Api::class)

package com.beeregg2001.komorebi.ui.setting

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.tv.material3.ExperimentalTvMaterial3Api
import com.beeregg2001.komorebi.data.SettingsRepository
import kotlinx.coroutines.launch

@Composable
internal fun ColumnScope.DebugCategorySection(
    controller: SettingNavigationController,
    repository: SettingsRepository,
    mainScrollState: ScrollState,
    playerDrmEnabled: Boolean,
) {
    val scope = rememberCoroutineScope()
    val focusRequesters = controller.focusRequesters

    DebugSettingsContent(
        playerDrmEnabled = playerDrmEnabled,
        onTogglePlayerDrm = { enabled ->
            scope.launch { repository.savePlayerDrmEnabled(enabled) }
        },
        drmR = focusRequesters.itemRequesters(SettingsCategory.DEBUG)[DebugItemIndex.PLAYER_DRM],
        sidebarR = focusRequesters.categoryRequester(SettingsCategory.DEBUG),
        onScrollToTop = { scope.launch { mainScrollState.animateScrollTo(0) } },
    ) { controller.recordRestoreTarget(it, SettingsCategory.DEBUG) }
}
