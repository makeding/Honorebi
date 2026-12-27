@file:OptIn(ExperimentalComposeUiApi::class, ExperimentalTvMaterial3Api::class)

package com.beeregg2001.komorebi.ui.setting

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.tv.material3.ExperimentalTvMaterial3Api
import com.beeregg2001.komorebi.R
import com.beeregg2001.komorebi.common.UiSoundEffectMode
import com.beeregg2001.komorebi.data.FocusScrollMode
import com.beeregg2001.komorebi.data.HomeSection
import com.beeregg2001.komorebi.data.PlayerClockMode
import com.beeregg2001.komorebi.data.SettingsRepository
import com.beeregg2001.komorebi.viewmodel.SettingsViewModel
import kotlinx.coroutines.launch

@Composable
internal fun ColumnScope.DisplayCategorySection(
    controller: SettingNavigationController,
    prefs: SettingPreferences,
    repository: SettingsRepository,
    viewModel: SettingsViewModel,
    mainScrollState: ScrollState,
    homeEnvironment: HomeEnvironment,
    isDefaultHome: Boolean,
    onRefreshDefaultHome: () -> Unit,
    screensaverEnabled: Boolean,
    screensaverShowUpcoming: Boolean,
    screensaverTimeout: Int,
    screensaverPlayerTimeout: Int,
    screensaverPlayerStyle: String,
    playerEndSleepMinutes: Int,
    screensaverSleepMinutes: Int,
    noSignalAllowSleep: Boolean,
    screensaverInterval: Int,
    screensaverTransition: String,
    screensaverImageCount: Int,
    batchItemRs: List<FocusRequester>,
) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val focusRequesters = controller.focusRequesters
    val themeSeason = resolveSettingThemeSeason(prefs.currentThemeName)
    val isLightTheme = isLightSettingTheme(prefs.currentThemeName)
    val appearanceFirstR = remember { FocusRequester() }
    val homeSectionCount = HomeSection.entries.count {
        prefs.homeSectionVisibility.isEnabled(it)
    }
    val displaySidebarR = focusRequesters.categoryRequester(SettingsCategory.DISPLAY)

    DisplayHubSettingsContent(
        firstRowR = focusRequesters.itemRequesters(SettingsCategory.DISPLAY)[0],
        appearanceFirstR = appearanceFirstR,
        sidebarR = displaySidebarR,
        scrollState = mainScrollState,
        isDialogOpen = controller.isDialogOpen,
        appearanceSummary = context.getString(
            R.string.setting_appearance_summary,
            prefs.timeFormat,
            if (screensaverEnabled) "ON" else "OFF",
        ),
        homeSummary = context.getString(
            R.string.setting_text_eee516a927c2,
            homeSectionCount,
            HomeSection.entries.size,
        ),
        launcherSummary = if (prefs.hideAppsTab) {
            context.getString(R.string.setting_apps_hidden)
        } else {
            context.getString(R.string.setting_columns, prefs.launcherAppColumns)
        },
        epgSummary = context.getString(
            R.string.setting_text_e8d18b72856c,
            prefs.epgColumnCount,
            prefs.epgVisibleHours,
        ),
        recordingSummary = context.getString(
            R.string.setting_recording_summary,
            context.getString(if (prefs.defaultRecordListView == "GRID") R.string.setting_grid else R.string.setting_list),
            prefs.postRecordingBatchList.size,
        ),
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
                        UiSoundEffectMode.entries.map { it.label to it.name },
                        prefs.uiSoundEffectsMode.name,
                    ) { selected ->
                        viewModel.updateUiSoundEffectsMode(UiSoundEffectMode.fromPreference(selected))
                    }
                },
                onEditFocusScrollMode = {
                    controller.activeDialog = SettingDialogState.Selection(
                        context.getString(R.string.setting_text_308e24f45c96),
                        FocusScrollMode.entries.map { it.label to it.name },
                        prefs.focusScrollMode.name,
                    ) { selected ->
                        viewModel.updateFocusScrollMode(FocusScrollMode.fromPreference(selected))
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
                        context.getString(R.string.setting_text_3df142eabe32, b.name),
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
