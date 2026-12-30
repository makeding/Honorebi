@file:OptIn(ExperimentalComposeUiApi::class, ExperimentalTvMaterial3Api::class)

package com.beeregg2001.komorebi.ui.setting

import com.beeregg2001.komorebi.data.JellyfinAudioAutoKaraokeMode
import com.beeregg2001.komorebi.viewmodel.SettingsViewModel
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.runtime.Composable
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.tv.material3.ExperimentalTvMaterial3Api
import com.beeregg2001.komorebi.R
import com.beeregg2001.komorebi.data.model.StreamQuality
import com.beeregg2001.komorebi.ui.video.smb.subtitle.SmbSubtitleSize
import com.beeregg2001.komorebi.ui.video.smb.subtitle.SmbSubtitleStyle
import kotlinx.coroutines.launch

@Composable
internal fun ColumnScope.PlaybackCategorySection(
    controller: SettingNavigationController,
    prefs: SettingPreferences,
    viewModel: SettingsViewModel,
    availableQualities: List<StreamQuality>,
    playerUiMode: String,
    autoCmSkip: String,
    recordedSeekStepSeconds: Int,
    preferOriginalMpegTs: String,
) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val focusRequesters = controller.focusRequesters
    val smbTitleMode by viewModel.smbTitleMode.collectAsStateWithLifecycle()
    val smbSubtitleEnabled by viewModel.smbSubtitleEnabled.collectAsStateWithLifecycle()
    val smbSubtitleStyle by viewModel.smbSubtitleStyle.collectAsStateWithLifecycle()
    val smbSubtitleSize by viewModel.smbSubtitleSize.collectAsStateWithLifecycle()
    val smbTitleModeR = remember { FocusRequester() }
    val smbSubtitleEnabledR = remember { FocusRequester() }
    val smbSubtitleStyleR = remember { FocusRequester() }
    val smbSubtitleSizeR = remember { FocusRequester() }

    val autoKaraokeMode by viewModel.autoKaraokeMode.collectAsStateWithLifecycle(initialValue = JellyfinAudioAutoKaraokeMode.OFF)
    val videoQualities = if (prefs.backendType == "EPGSTATION") {
        listOf(StreamQuality(context.getString(R.string.player_quality_direct), "direct", isRawTs = true))
    } else availableQualities
    PlaybackSettingsContent(
        autoKaraokeMode,
        { mode -> scope.launch { viewModel.actions.setAutoKaraokeMode(mode) } },
        prefs.liveQuality,
        prefs.videoQuality,
        prefs.liveSubtitleDefault,
        prefs.videoSubtitleDefault,
        prefs.subtitleFont,
        prefs.audioOutputMode,
        playerUiMode,
        autoCmSkip,
        recordedSeekStepSeconds,
        preferOriginalMpegTs,
        prefs.labAllowMirakurunDual,
        availableQualities,
        videoQualities,
        focusRequesters.itemRequesters(SettingsCategory.PLAYBACK)[0],
        focusRequesters.itemRequesters(SettingsCategory.PLAYBACK)[1],
        focusRequesters.itemRequesters(SettingsCategory.PLAYBACK)[2],
        focusRequesters.itemRequesters(SettingsCategory.PLAYBACK)[3],
        focusRequesters.itemRequesters(SettingsCategory.PLAYBACK)[10],
        focusRequesters.itemRequesters(SettingsCategory.PLAYBACK)[4],
        focusRequesters.itemRequesters(SettingsCategory.PLAYBACK)[6],
        focusRequesters.itemRequesters(SettingsCategory.PLAYBACK)[7],
        focusRequesters.seekStepRequester,
        focusRequesters.itemRequesters(SettingsCategory.PLAYBACK)[8],
        focusRequesters.itemRequesters(SettingsCategory.PLAYBACK)[11],
        focusRequesters.categoryRequester(SettingsCategory.PLAYBACK),
        {
            controller.activeDialog = SettingDialogState.Selection(
                context.getString(R.string.appstrings_dialog_quality_title),
                availableQualities.map { it.label to it.value },
                if (availableQualities.any { it.value == prefs.liveQuality }) prefs.liveQuality else availableQualities.firstOrNull()?.value
                    ?: "",
            ) {
                scope.launch { viewModel.actions.setLiveQuality(it) }
            }
        },
        {
            controller.activeDialog = SettingDialogState.Selection(
                context.getString(R.string.appstrings_dialog_quality_title),
                videoQualities.map { it.label to it.value },
                if (videoQualities.any { it.value == prefs.videoQuality }) prefs.videoQuality else videoQualities.firstOrNull()?.value
                    ?: "",
            ) {
                scope.launch { viewModel.actions.setVideoQuality(it) }
            }
        },
        {
            scope.launch { viewModel.actions.setLiveSubtitleDefault(prefs.liveSubtitleDefault != "ON") }
        },
        {
            scope.launch { viewModel.actions.setVideoSubtitleDefault(prefs.videoSubtitleDefault != "ON") }
        },
        {
            controller.activeDialog = SettingDialogState.Selection(
                context.getString(R.string.appstrings_dialog_subtitle_font_title),
                listOf(
                    context.getString(R.string.appstrings_settings_value_font_default) to "default",
                    context.getString(R.string.appstrings_settings_value_font_arib) to "arib",
                ),
                prefs.subtitleFont,
            ) {
                scope.launch { viewModel.actions.setSubtitleFont(it) }
            }
        },
        {
            controller.activeDialog = SettingDialogState.Selection(
                context.getString(R.string.appstrings_dialog_audio_output_title),
                listOf(
                    context.getString(R.string.appstrings_settings_value_audio_downmix_desc) to "DOWNMIX",
                    context.getString(R.string.appstrings_settings_value_audio_passthrough_desc) to "PASSTHROUGH",
                ),
                prefs.audioOutputMode,
            ) {
                scope.launch { viewModel.actions.setAudioOutputMode(it) }
            }
        },
        {
            controller.activeDialog = SettingDialogState.Selection(
                context.getString(R.string.setting_text_ff3815a0fe65),
                listOf(
                    context.getString(R.string.setting_text_5bb56751ab95) to "MODERN",
                    context.getString(R.string.setting_text_56f57f034fa4) to "CLASSIC",
                ),
                playerUiMode,
            ) {
                scope.launch { viewModel.actions.setPlayerUiMode(it) }
            }
        },
        {
            controller.activeDialog = SettingDialogState.Selection(
                context.getString(R.string.setting_text_fba24fb95253),
                listOf(
                    context.getString(R.string.setting_text_17b500293e98) to "OFF",
                    context.getString(R.string.setting_text_ed71fc0f6bb5) to "MANUAL",
                    context.getString(R.string.setting_text_9a0688084617) to "AUTO",
                ),
                autoCmSkip,
            ) {
                scope.launch { viewModel.actions.setAutoCmSkip(it) }
            }
        },
        {
            controller.activeDialog = SettingDialogState.Selection(
                context.getString(R.string.setting_text_f20d7d5c16cb),
                listOf(
                    context.getString(R.string.setting_text_855b0c0979af) to "5",
                    context.getString(R.string.setting_text_406e1ddfd881) to "10",
                    context.getString(R.string.setting_text_785fde114bd1) to "15",
                    context.getString(R.string.setting_text_d31f1d5a272b) to "30",
                ),
                recordedSeekStepSeconds.toString(),
            ) {
                scope.launch { viewModel.actions.setRecordedSeekStepSeconds(it) }
            }
        },
        {
            scope.launch { viewModel.actions.setPreferOriginalMpegTs(preferOriginalMpegTs != "ON") }
        },
        {
            if (prefs.labAllowMirakurunDual == "OFF") {
                controller.activeDialog = SettingDialogState.ConfirmClear(
                    context.getString(R.string.setting_text_fd39b16917e8),
                    context.getString(R.string.setting_text_e958c25bf687),
                    confirmButtonText = context.getString(R.string.setting_text_3a2bb8c35fca),
                ) {
                    scope.launch { viewModel.actions.setLabAllowMirakurunDual(true) }
                }
            } else {
                scope.launch { viewModel.actions.setLabAllowMirakurunDual(false) }
            }
        },
        onClick = { controller.recordRestoreTarget(it, SettingsCategory.PLAYBACK) },
        smbTitleMode = smbTitleMode,
        smbTitleModeR = smbTitleModeR,
        onSmbTitleMode = {
            controller.activeDialog = SettingDialogState.Selection(
                context.getString(R.string.setting_text_7a8f841c37b5),
                listOf(
                    context.getString(R.string.setting_text_057e5fccf501) to "FRIENDLY",
                    context.getString(R.string.setting_text_5fbd722132bf) to "RAW",
                ),
                smbTitleMode,
            ) {
                scope.launch { viewModel.actions.setSmbTitleMode(it) }
            }
        },
        smbSubtitleEnabled = smbSubtitleEnabled,
        smbSubtitleEnabledR = smbSubtitleEnabledR,
        onSmbSubtitleEnabled = {
            scope.launch { viewModel.actions.setSmbSubtitleEnabled(smbSubtitleEnabled != "ON") }
        },
        smbSubtitleStyle = smbSubtitleStyle,
        smbSubtitleStyleR = smbSubtitleStyleR,
        onSmbSubtitleStyle = {
            controller.activeDialog = SettingDialogState.Selection(
                context.getString(R.string.setting_text_83286de850a1),
                SmbSubtitleStyle.entries.map { context.getString(it.label) to it.key },
                smbSubtitleStyle,
            ) {
                scope.launch { viewModel.actions.setSmbSubtitleStyle(it) }
            }
        },
        smbSubtitleSize = smbSubtitleSize,
        smbSubtitleSizeR = smbSubtitleSizeR,
        onSmbSubtitleSize = {
            controller.activeDialog = SettingDialogState.Selection(
                context.getString(R.string.setting_text_c419436b2cf1),
                SmbSubtitleSize.entries.map { context.getString(it.label) to it.key },
                smbSubtitleSize,
            ) {
                scope.launch { viewModel.actions.setSmbSubtitleSize(it) }
            }
        },
    )
}
