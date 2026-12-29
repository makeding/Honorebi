@file:OptIn(ExperimentalComposeUiApi::class, ExperimentalTvMaterial3Api::class)

package com.beeregg2001.komorebi.ui.setting

import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.runtime.Composable
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.platform.LocalContext
import androidx.core.os.LocaleListCompat
import androidx.tv.material3.ExperimentalTvMaterial3Api
import com.beeregg2001.komorebi.R
import com.beeregg2001.komorebi.data.SettingsRepository
import com.beeregg2001.komorebi.data.StartupFocusTarget
import com.beeregg2001.komorebi.data.model.Channel
import com.beeregg2001.komorebi.data.model.NHKExclusionMode
import com.beeregg2001.komorebi.viewmodel.SettingsViewModel
import kotlinx.coroutines.launch

@Composable
internal fun ColumnScope.GeneralCategorySection(
    controller: SettingNavigationController,
    prefs: SettingPreferences,
    repository: SettingsRepository,
    viewModel: SettingsViewModel,
    flatChannels: List<Channel>,
) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val focusRequesters = controller.focusRequesters
    val appLanguage = AppCompatDelegate.getApplicationLocales().toLanguageTags()
    val languageOptions = listOf(
        context.getString(R.string.setting_language_system) to "",
        "日本語" to "ja",
        "English" to "en",
        "简体中文" to "zh-CN",
        "繁體中文" to "zh-TW",
    )
    val startupTabOptions = listOf(
        context.getString(R.string.setting_text_ed28cf13bde2) to "ホーム",
        context.getString(R.string.setting_text_5a7f3c7a75e2) to "ライブ",
        context.getString(R.string.setting_text_c6ae2b3d5bc2) to "アプリ",
        context.getString(R.string.setting_text_22eacaa76e4f) to "放送中",
        context.getString(R.string.setting_text_6f08bb70da36) to "ビデオ",
        context.getString(R.string.setting_text_6659858f019b) to "番組表",
        context.getString(R.string.setting_text_da3cf305c474) to "録画予約",
    )

    GeneralSettingsContent(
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
        viewModel.nhkExclusionState.collectAsStateWithLifecycle().value.mode.displayLabel,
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
                context.getString(R.string.setting_language),
                languageOptions,
                appLanguage,
            ) { AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(it)) }
        },
        prefs.showBangumiChineseInfo,
        focusRequesters.itemRequesters(SettingsCategory.GENERAL)[9],
        { viewModel.toggleShowBangumiChineseInfo() },
        focusRequesters.categoryRequester(SettingsCategory.GENERAL),
    ) { controller.recordRestoreTarget(it, SettingsCategory.GENERAL) }
}
