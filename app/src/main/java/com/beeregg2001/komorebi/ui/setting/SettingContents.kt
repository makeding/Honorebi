@file:OptIn(ExperimentalComposeUiApi::class)

package com.beeregg2001.komorebi.ui.setting

import android.os.Build
import android.widget.Toast
import androidx.annotation.RequiresApi
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Launch
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.*
import androidx.compose.runtime.*
import com.beeregg2001.komorebi.ui.components.HonorebiMark
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.tv.material3.*
import com.beeregg2001.komorebi.BuildConfig
import com.beeregg2001.komorebi.R
import com.beeregg2001.komorebi.data.model.StreamQuality
import com.beeregg2001.komorebi.ui.home.UpgradeTourTargetId
import com.beeregg2001.komorebi.ui.home.upgradeSpotlightTarget
import com.beeregg2001.komorebi.ui.theme.KomorebiTheme
import com.beeregg2001.komorebi.viewmodel.PostRecordingBatch
import com.beeregg2001.komorebi.viewmodel.SmbServer
import java.time.LocalTime
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import androidx.lifecycle.compose.collectAsStateWithLifecycle

@Composable
private fun ValidationErrorText(message: String) {
    Row(
        modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = Icons.Default.Warning,
            contentDescription = "Error",
            tint = Color(0xFFE53935),
            modifier = Modifier.size(20.dp)
        )
        Spacer(modifier = Modifier.width(12.dp))
        Text(
            text = message,
            style = MaterialTheme.typography.bodyMedium,
            color = Color(0xFFE53935),
            fontWeight = FontWeight.Bold
        )
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun GeneralSettingsContent(
    startupTab: String,
    startupFocusTargetLabel: String,
    startupChannelName: String,
    startupTabR: FocusRequester,
    startupFocusTargetR: FocusRequester,
    startupChannelR: FocusRequester,
    onEditStartupTab: () -> Unit,
    onEditStartupFocusTarget: () -> Unit,
    onEditStartupChannel: () -> Unit,
    nhkExclusionLabel: String,
    nhkExclusionR: FocusRequester,
    onEditNHKExclusion: () -> Unit,
    lateNightWatchMode: String,
    lateNightWatchR: FocusRequester,
    onToggleLateNightWatch: () -> Unit,
    spoilerBlurEnabled: String,
    spoilerBlurR: FocusRequester,
    onToggleSpoilerBlur: () -> Unit,
    jikkyoFestivalAlert: String,
    jikkyoFestivalR: FocusRequester,
    onToggleJikkyoFestival: () -> Unit,
    cmPanicZapEnabled: String,
    cmPanicZapR: FocusRequester,
    onToggleCmPanicZap: () -> Unit,
    commentWordCounter: String,
    commentWordCounterR: FocusRequester,
    onToggleWordCounter: () -> Unit,
    randomGachaEnabled: String,
    randomGachaR: FocusRequester,
    onToggleRandomGacha: () -> Unit,
    languageLabel: String,
    languageR: FocusRequester,
    onEditLanguage: () -> Unit,
    showBangumiChineseInfo: Boolean,
    showBangumiChineseInfoR: FocusRequester,
    onToggleShowBangumiChineseInfo: () -> Unit,
    sidebarR: FocusRequester,
    onClick: (FocusRequester) -> Unit,
) {
    val context = LocalContext.current
    Column(verticalArrangement = Arrangement.spacedBy(24.dp)) {
        var extrasExpanded by remember { mutableStateOf(false) }
        val extrasToggleR = remember { FocusRequester() }
        val extrasEnabledCount = listOf(
            lateNightWatchMode,
            spoilerBlurEnabled,
            jikkyoFestivalAlert,
            cmPanicZapEnabled,
            commentWordCounter,
            randomGachaEnabled,
        ).count { it == "ON" }

        Text(
            context.getString(R.string.appstrings_settings_category_general),
            style = MaterialTheme.typography.headlineMedium,
            color = KomorebiTheme.colors.textPrimary,
            fontWeight = FontWeight.Bold
        )

        SettingsSection(context.getString(R.string.setting_text_e4d370f74e66)) {
            SettingItem(
                title = context.getString(R.string.appstrings_settings_item_startup_tab),
                value = startupTab,
                icon = Icons.AutoMirrored.Filled.Launch,
                modifier = Modifier
                    .focusRequester(startupTabR)
                    .focusProperties {
                        left = sidebarR
                        up = FocusRequester.Cancel
                        down = startupFocusTargetR
                    },
                onClick = { onClick(startupTabR); onEditStartupTab() }
            )
            SettingItem(
                title = context.getString(R.string.appstrings_settings_item_startup_focus_target),
                value = startupFocusTargetLabel,
                icon = Icons.Default.CenterFocusStrong,
                modifier = Modifier
                    .focusRequester(startupFocusTargetR)
                    .focusProperties {
                        left = sidebarR
                        up = startupTabR
                        down = startupChannelR
                    },
                onClick = { onClick(startupFocusTargetR); onEditStartupFocusTarget() }
            )
            SettingItem(
                title = context.getString(R.string.appstrings_settings_item_startup_channel),
                value = startupChannelName,
                icon = Icons.Default.LiveTv,
                modifier = Modifier
                    .focusRequester(startupChannelR)
                    .focusProperties {
                        left = sidebarR
                        up = startupFocusTargetR
                        down = nhkExclusionR
                    },
                onClick = { onClick(startupChannelR); onEditStartupChannel() }
            )
        }

        SettingsSection(context.getString(R.string.setting_text_940099dd6879)) {
            SettingItem(
                context.getString(R.string.setting_text_2a8f5a815a91),
                nhkExclusionLabel,
                Icons.Default.Block,
                modifier = Modifier.focusRequester(nhkExclusionR).focusProperties {
                    left = sidebarR
                    up = startupChannelR
                    down = languageR
                },
                focusedContainerColor = Color(0xFFFFE600),
                focusedContentColor = Color(0xFF0067A8),
                onClick = { onClick(nhkExclusionR); onEditNHKExclusion() },
            )
        }

        SettingsSection(context.getString(R.string.setting_language)) {
            SettingItem(
                title = context.getString(R.string.setting_language),
                value = languageLabel,
                icon = Icons.Default.Language,
                modifier = Modifier.focusRequester(languageR).focusProperties {
                    left = sidebarR
                    up = nhkExclusionR
                    down = showBangumiChineseInfoR
                },
                onClick = { onClick(languageR); onEditLanguage() },
            )
            SettingItem(
                title = context.getString(R.string.setting_text_018e099c74a6),
                value = if (showBangumiChineseInfo) "ON" else "OFF",
                icon = Icons.Default.Translate,
                modifier = Modifier
                    .focusRequester(showBangumiChineseInfoR)
                    .focusProperties {
                        left = sidebarR
                        up = languageR
                        down = extrasToggleR
                    },
                onClick = { onClick(showBangumiChineseInfoR); onToggleShowBangumiChineseInfo() },
            )
        }

        SettingsSection(context.getString(R.string.setting_text_751e90252ee2)) {
            SettingExpandRow(
                title = context.getString(R.string.setting_text_61e920cfc22e),
                summary = if (extrasEnabledCount == 0) context.getString(R.string.setting_text_635344ab4e4f) else context.getString(R.string.setting_text_86096bd47da9 , extrasEnabledCount),
                expanded = extrasExpanded,
                requester = extrasToggleR,
                sidebarR = sidebarR,
                upR = showBangumiChineseInfoR,
                downR = if (extrasExpanded) lateNightWatchR else FocusRequester.Cancel,
                onClick = onClick,
                onToggle = { extrasExpanded = !extrasExpanded },
            )
            if (extrasExpanded) {
                SettingItem(
                    context.getString(R.string.setting_text_64a1c484e704),
                    lateNightWatchMode,
                    Icons.Default.Nightlight,
                    modifier = Modifier.focusRequester(lateNightWatchR).focusProperties {
                        left = sidebarR
                        up = extrasToggleR
                        down = spoilerBlurR
                    },
                    onClick = { onClick(lateNightWatchR); onToggleLateNightWatch() },
                )
                SettingItem(
                    context.getString(R.string.setting_text_1b87f6666e35),
                    spoilerBlurEnabled,
                    Icons.Default.VisibilityOff,
                    modifier = Modifier.focusRequester(spoilerBlurR).focusProperties {
                        left = sidebarR
                        up = lateNightWatchR
                        down = jikkyoFestivalR
                    },
                    onClick = { onClick(spoilerBlurR); onToggleSpoilerBlur() },
                )
                SettingItem(
                    context.getString(R.string.setting_text_235965770e6c),
                    jikkyoFestivalAlert,
                    Icons.Default.NotificationsActive,
                    modifier = Modifier.focusRequester(jikkyoFestivalR).focusProperties {
                        left = sidebarR
                        up = spoilerBlurR
                        down = cmPanicZapR
                    },
                    onClick = { onClick(jikkyoFestivalR); onToggleJikkyoFestival() },
                )
                SettingItem(
                    context.getString(R.string.setting_text_e98aeb1beaf5),
                    cmPanicZapEnabled,
                    Icons.Default.Bolt,
                    modifier = Modifier.focusRequester(cmPanicZapR).focusProperties {
                        left = sidebarR
                        up = jikkyoFestivalR
                        down = commentWordCounterR
                    },
                    onClick = { onClick(cmPanicZapR); onToggleCmPanicZap() },
                )
                SettingItem(
                    context.getString(R.string.setting_text_8b941a1d2d41),
                    commentWordCounter,
                    Icons.Default.BarChart,
                    modifier = Modifier.focusRequester(commentWordCounterR).focusProperties {
                        left = sidebarR
                        up = cmPanicZapR
                        down = randomGachaR
                    },
                    onClick = { onClick(commentWordCounterR); onToggleWordCounter() },
                )
                SettingItem(
                    context.getString(R.string.home_extra_9),
                    randomGachaEnabled,
                    Icons.Default.Casino,
                    modifier = Modifier.focusRequester(randomGachaR).focusProperties {
                        left = sidebarR
                        up = commentWordCounterR
                        down = FocusRequester.Cancel
                    },
                    onClick = { onClick(randomGachaR); onToggleRandomGacha() },
                )
            }
        }
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun RecordingSettingsContent(
    defaultRecordListView: String,
    onEditDefaultView: () -> Unit,
    batchList: List<PostRecordingBatch>,
    onAdd: () -> Unit,
    onDelete: (PostRecordingBatch) -> Unit,
    recordViewR: FocusRequester,
    addR: FocusRequester,
    itemRs: List<FocusRequester>,
    sidebarR: FocusRequester,
    onClick: (FocusRequester) -> Unit
) {
    val context = LocalContext.current
    val colors = KomorebiTheme.colors
    Column(verticalArrangement = Arrangement.spacedBy(24.dp)) {
        Text(
            context.getString(R.string.setting_text_acd9fdef7e11),
            style = MaterialTheme.typography.headlineMedium,
            color = colors.textPrimary,
            fontWeight = FontWeight.Bold
        )

        SettingsSection(context.getString(R.string.appstrings_settings_section_record_list)) {
            SettingItem(
                context.getString(R.string.appstrings_settings_item_default_record_view),
                if (defaultRecordListView == "GRID") context.getString(R.string.appstrings_settings_value_view_grid) else context.getString(R.string.appstrings_settings_value_view_list),
                Icons.Default.GridView,
                modifier = Modifier
                    .focusRequester(recordViewR)
                    .focusProperties {
                        left = sidebarR
                        up = FocusRequester.Cancel
                        down = addR
                    },
                onClick = { onClick(recordViewR); onEditDefaultView() }
            )
        }

        SettingsSection(context.getString(R.string.setting_text_c86bd4f60bc9)) {
            SettingItem(
                title = context.getString(R.string.setting_text_c26053562f10),
                value = "",
                icon = Icons.Default.Add,
                modifier = Modifier
                    .focusRequester(addR)
                    .focusProperties {
                        left = sidebarR
                        up = recordViewR
                        down =
                            if (batchList.isEmpty()) FocusRequester.Cancel else itemRs.firstOrNull()
                                ?: FocusRequester.Cancel
                    },
                onClick = { onClick(addR); onAdd() }
            )

            if (batchList.isEmpty()) {
                Text(
                    context.getString(R.string.setting_text_e639550cd414),
                    modifier = Modifier.padding(16.dp),
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.textSecondary.copy(0.6f)
                )
            } else {
                batchList.forEachIndexed { index, batch ->
                    val requester = itemRs.getOrNull(index) ?: remember { FocusRequester() }
                    val isLast = index == batchList.lastIndex
                    SettingItem(
                        title = batch.name,
                        value = context.getString(R.string.setting_text_5cbdf1fd7082),
                        icon = Icons.Default.Terminal,
                        modifier = Modifier
                            .focusRequester(requester)
                            .focusProperties {
                                left = sidebarR
                                up = if (index == 0) addR else itemRs[index - 1]
                                down = if (isLast) FocusRequester.Cancel else itemRs[index + 1]
                            },
                        onClick = { onClick(requester); onDelete(batch) }
                    )
                }
            }
        }
    }
}


@Composable
fun PlaybackSettingsContent(
    liveQ: String,
    videoQ: String,
    liveSub: String,
    videoSub: String,
    subtitleFont: String,
    audioMode: String,
    uiMode: String,
    autoCmSkip: String,
    seekStepSeconds: Int,
    preferOriginalMpegTs: String,
    mirakurunDual: String,
    availableQualities: List<StreamQuality>,
    liveR: FocusRequester,
    videoR: FocusRequester,
    liveSubR: FocusRequester,
    videoSubR: FocusRequester,
    subtitleFontR: FocusRequester,
    audioR: FocusRequester,
    uiModeR: FocusRequester,
    autoCmSkipR: FocusRequester,
    seekStepR: FocusRequester,
    preferOriginalR: FocusRequester,
    mirakurunDualR: FocusRequester,
    sidebarR: FocusRequester,
    onL: () -> Unit,
    onV: () -> Unit,
    onLiveSub: () -> Unit,
    onVideoSub: () -> Unit,
    onSubtitleFont: () -> Unit,
    onAudioMode: () -> Unit,
    onUiMode: () -> Unit,
    onAutoCmSkip: () -> Unit,
    onSeekStep: () -> Unit,
    onPreferOriginalMpegTs: () -> Unit,
    onToggleMirakurunDual: () -> Unit,
    onClick: (FocusRequester) -> Unit,
    smbTitleMode: String = "FRIENDLY",
    smbTitleModeR: FocusRequester = remember { FocusRequester() },
    onSmbTitleMode: () -> Unit = {},
    smbSubtitleEnabled: String = "OFF",
    smbSubtitleEnabledR: FocusRequester = remember { FocusRequester() },
    onSmbSubtitleEnabled: () -> Unit = {},
    smbSubtitleStyle: String = "OUTLINE",
    smbSubtitleStyleR: FocusRequester = remember { FocusRequester() },
    onSmbSubtitleStyle: () -> Unit = {},
    smbSubtitleSize: String = "MEDIUM",
    smbSubtitleSizeR: FocusRequester = remember { FocusRequester() },
    onSmbSubtitleSize: () -> Unit = {},
) {
    val context = LocalContext.current
    Column(verticalArrangement = Arrangement.spacedBy(24.dp)) {
        val smbToggleR = remember { FocusRequester() }
        val experimentalToggleR = remember { FocusRequester() }
        var smbExpanded by remember { mutableStateOf(false) }
        var experimentalExpanded by remember { mutableStateOf(false) }

        Text(
            context.getString(R.string.appstrings_settings_category_playback),
            style = MaterialTheme.typography.headlineMedium,
            color = KomorebiTheme.colors.textPrimary,
            fontWeight = FontWeight.Bold
        )
        SettingsSection(context.getString(R.string.appstrings_settings_section_quality)) {
            SettingItem(
                context.getString(R.string.appstrings_settings_item_live_quality),
                availableQualities.find { it.value == liveQ }?.label
                    ?: availableQualities.firstOrNull()?.label ?: "Unknown",
                Icons.Default.LiveTv,
                modifier = Modifier
                    .focusRequester(liveR)
                    .focusProperties {
                        left = sidebarR
                        up = FocusRequester.Cancel
                        down = videoR
                    },
                onClick = { onClick(liveR); onL() })
            SettingItem(
                context.getString(R.string.appstrings_settings_item_video_quality),
                availableQualities.find { it.value == videoQ }?.label
                    ?: availableQualities.firstOrNull()?.label ?: "Unknown",
                Icons.Default.VideoFile,
                modifier = Modifier
                    .focusRequester(videoR)
                    .focusProperties {
                        left = sidebarR
                        up = liveR
                        down = preferOriginalR
                    },
                onClick = { onClick(videoR); onV() })
            SettingItem(
                title = context.getString(R.string.setting_text_f727fa7c1bea),
                value = if (preferOriginalMpegTs == "ON") context.getString(R.string.setting_text_8dd88b62ef9a) else context.getString(R.string.setting_text_7a2074030369),
                icon = Icons.Default.HighQuality,
                modifier = Modifier
                    .focusRequester(preferOriginalR)
                    .focusProperties {
                        left = sidebarR
                        up = videoR
                        down = liveSubR
                    },
                onClick = {
                    onClick(preferOriginalR)
                    onPreferOriginalMpegTs()
                }
            )
        }
        SettingsSection(context.getString(R.string.appstrings_settings_section_subtitle_audio)) {
            SettingItem(
                context.getString(R.string.appstrings_settings_item_live_subtitle_default),
                liveSub,
                Icons.Default.Subtitles,
                modifier = Modifier
                    .focusRequester(liveSubR)
                    .focusProperties {
                        left = sidebarR
                        up = preferOriginalR
                        down = videoSubR
                    },
                onClick = { onClick(liveSubR); onLiveSub() })
            SettingItem(
                context.getString(R.string.appstrings_settings_item_video_subtitle_default),
                videoSub,
                Icons.Default.ClosedCaption,
                modifier = Modifier
                    .focusRequester(videoSubR)
                    .focusProperties {
                        left = sidebarR
                        up = liveSubR
                        down = subtitleFontR
                    },
                onClick = { onClick(videoSubR); onVideoSub() })
            SettingItem(
                context.getString(R.string.appstrings_settings_item_subtitle_font),
                if (subtitleFont == "arib") context.getString(R.string.appstrings_settings_value_font_arib) else context.getString(R.string.appstrings_settings_value_font_default),
                Icons.Default.TextFields,
                modifier = Modifier
                    .focusRequester(subtitleFontR)
                    .focusProperties {
                        left = sidebarR
                        up = videoSubR
                        down = audioR
                    },
                onClick = { onClick(subtitleFontR); onSubtitleFont() })
            SettingItem(
                context.getString(R.string.appstrings_settings_item_audio_output_mode),
                if (audioMode == "DOWNMIX") context.getString(R.string.appstrings_settings_value_audio_downmix) else context.getString(R.string.appstrings_settings_value_audio_passthrough),
                Icons.Default.AudioFile,
                modifier = Modifier
                    .focusRequester(audioR)
                    .focusProperties {
                        left = sidebarR
                        up = subtitleFontR
                        down = uiModeR
                    },
                onClick = { onClick(audioR); onAudioMode() })
        }

        SettingsSection(context.getString(R.string.setting_text_a8357800080e)) {
            SettingItem(
                title = context.getString(R.string.setting_text_ff3815a0fe65),
                value = if (uiMode == "CLASSIC") context.getString(R.string.setting_text_56f57f034fa4) else context.getString(R.string.setting_text_5bb56751ab95),
                icon = Icons.Default.SettingsRemote,
                modifier = Modifier
                    .focusRequester(uiModeR)
                    .focusProperties {
                        left = sidebarR
                        up = audioR
                        down = autoCmSkipR
                    },
                onClick = { onClick(uiModeR); onUiMode() }
            )

            SettingItem(
                title = context.getString(R.string.setting_text_fba24fb95253),
                value = when (autoCmSkip) {
                    "MANUAL" -> context.getString(R.string.setting_text_1aea84a97efe)
                    "AUTO" -> context.getString(R.string.setting_text_9a0688084617)
                    else -> context.getString(R.string.setting_text_17b500293e98)
                },
                icon = Icons.Default.FastForward,
                modifier = Modifier
                    .focusRequester(autoCmSkipR)
                    .focusProperties {
                        left = sidebarR
                        up = uiModeR
                        down = seekStepR
                    },
                onClick = { onClick(autoCmSkipR); onAutoCmSkip() }
            )

            SettingItem(
                title = context.getString(R.string.setting_text_f20d7d5c16cb),
                value = context.getString(R.string.setting_text_5b1edce6ce93 , seekStepSeconds),
                icon = Icons.Default.FastForward,
                modifier = Modifier
                    .focusRequester(seekStepR)
                    .focusProperties {
                        left = sidebarR
                        up = autoCmSkipR
                        down = smbToggleR
                    },
                onClick = { onClick(seekStepR); onSeekStep() }
            )
        }

    val autoKaraokeModeR = remember { FocusRequester() }
    val settingsRepository = remember(context) { com.beeregg2001.komorebi.data.resolveSettingsRepository(context) }
    val autoKaraokeMode by settingsRepository.jellyfinAudioAutoKaraokeMode.collectAsStateWithLifecycle(
        initialValue = com.beeregg2001.komorebi.data.JellyfinAudioAutoKaraokeMode.OFF,
    )
    val autoKaraokeScope = rememberCoroutineScope()

        SettingsSection(context.getString(R.string.setting_text_3814429c26f1)) {
            SettingExpandRow(
                title = context.getString(R.string.setting_text_7042a09f3fcb),
                summary = context.getString(R.string.setting_text_fd77652a786c),
                expanded = smbExpanded,
                requester = smbToggleR,
                sidebarR = sidebarR,
                upR = seekStepR,
                downR = if (smbExpanded) smbTitleModeR else experimentalToggleR,
                onClick = onClick,
                onToggle = { smbExpanded = !smbExpanded },
            )
            if (smbExpanded) {
                SettingItem(
                    title = context.getString(R.string.setting_text_c3e60ff3937f),
                    value = if (smbTitleMode == "RAW") context.getString(R.string.setting_text_5fbd722132bf) else context.getString(R.string.setting_text_3e588af6a3f6),
                    icon = Icons.Default.Subtitles,
                    modifier = Modifier.focusRequester(smbTitleModeR).focusProperties {
                        left = sidebarR
                        up = smbToggleR
                        down = smbSubtitleEnabledR
                    },
                    onClick = { onClick(smbTitleModeR); onSmbTitleMode() }
                )
                SettingItem(
                    title = context.getString(R.string.setting_text_bb866132a4ad),
                    value = if (smbSubtitleEnabled == "ON") context.getString(R.string.setting_text_a46924362170) else context.getString(R.string.setting_text_1b7867f00d6b),
                    icon = Icons.Default.Subtitles,
                    modifier = Modifier.focusRequester(smbSubtitleEnabledR).focusProperties {
                        left = sidebarR
                        up = smbTitleModeR
                        down = smbSubtitleStyleR
                    },
                    onClick = { onClick(smbSubtitleEnabledR); onSmbSubtitleEnabled() }
                )
                SettingItem(
                    title = context.getString(R.string.setting_text_f6a2cdd9f512),
                    value = context.getString(com.beeregg2001.komorebi.ui.video.smb.subtitle.SmbSubtitleStyle.fromKey(smbSubtitleStyle).label),
                    icon = Icons.Default.Subtitles,
                    modifier = Modifier.focusRequester(smbSubtitleStyleR).focusProperties {
                        left = sidebarR
                        up = smbSubtitleEnabledR
                        down = smbSubtitleSizeR
                    },
                    onClick = { onClick(smbSubtitleStyleR); onSmbSubtitleStyle() }
                )
                SettingItem(
                    title = context.getString(R.string.setting_text_767a4ec1e712),
                    value = context.getString(com.beeregg2001.komorebi.ui.video.smb.subtitle.SmbSubtitleSize.fromKey(smbSubtitleSize).label),
                    icon = Icons.Default.Subtitles,
                    modifier = Modifier.focusRequester(smbSubtitleSizeR).focusProperties {
                        left = sidebarR
                        up = smbSubtitleStyleR
                        down = autoKaraokeModeR
                    },
                    onClick = { onClick(smbSubtitleSizeR); onSmbSubtitleSize() }
                )
                SettingItem(
                    title = context.getString(R.string.setting_jellyfin_audio_auto_karaoke),
                    value = when (autoKaraokeMode) {
                        com.beeregg2001.komorebi.data.JellyfinAudioAutoKaraokeMode.OFF -> context.getString(R.string.setting_jellyfin_audio_auto_karaoke_off)
                        com.beeregg2001.komorebi.data.JellyfinAudioAutoKaraokeMode.AFTER_5S -> context.getString(R.string.setting_jellyfin_audio_auto_karaoke_5s)
                        com.beeregg2001.komorebi.data.JellyfinAudioAutoKaraokeMode.IMMEDIATE -> context.getString(R.string.setting_jellyfin_audio_auto_karaoke_immediate)
                    },
                    icon = Icons.Default.MusicNote,
                    modifier = Modifier.focusRequester(autoKaraokeModeR).focusProperties {
                        left = sidebarR
                        up = smbSubtitleSizeR
                        down = experimentalToggleR
                    },
                    onClick = {
                        onClick(autoKaraokeModeR)
                        autoKaraokeScope.launch {
                            val values = com.beeregg2001.komorebi.data.JellyfinAudioAutoKaraokeMode.entries
                            val next = values[(autoKaraokeMode.ordinal + 1) % values.size]
                            settingsRepository.saveString(
                                com.beeregg2001.komorebi.data.SettingsRepository.JELLYFIN_AUDIO_AUTO_KARAOKE_MODE,
                                next.prefValue,
                            )
                        }
                    },
                )
            }
        }

        SettingsSection(context.getString(R.string.setting_text_13d0c6ddf84b)) {
            SettingExpandRow(
                title = context.getString(R.string.setting_text_6567f5570f0b),
                summary = if (mirakurunDual == "ON") context.getString(R.string.setting_text_f6ded1669137) else context.getString(R.string.setting_text_7a2074030369),
                expanded = experimentalExpanded,
                requester = experimentalToggleR,
                sidebarR = sidebarR,
                upR = if (smbExpanded) autoKaraokeModeR else smbToggleR,
                downR = if (experimentalExpanded) mirakurunDualR else FocusRequester.Cancel,
                onClick = onClick,
                onToggle = { experimentalExpanded = !experimentalExpanded },
            )
            if (experimentalExpanded) {
                SettingItem(
                    title = context.getString(R.string.setting_text_ed5cf506cac6),
                    value = if (mirakurunDual == "ON") context.getString(R.string.setting_text_8dd88b62ef9a) else context.getString(R.string.setting_text_7a2074030369),
                    icon = Icons.Default.VerticalSplit,
                    modifier = Modifier.focusRequester(mirakurunDualR).focusProperties {
                        left = sidebarR
                        up = experimentalToggleR
                        down = FocusRequester.Cancel
                    },
                    onClick = { onClick(mirakurunDualR); onToggleMirakurunDual() }
                )
            }
        }
    }
}

@Composable
fun EpgSettingsContent(
    pref: SettingPreferences,
    onEditColumn: () -> Unit,
    onEditHour: () -> Unit,
    onEditFontSize: () -> Unit,
    colR: FocusRequester,
    hourR: FocusRequester,
    fontR: FocusRequester,
    sidebarR: FocusRequester,
    onClick: (FocusRequester) -> Unit
) {
    val context = LocalContext.current
    Column(verticalArrangement = Arrangement.spacedBy(24.dp)) {
        Text(
            context.getString(R.string.setting_text_c49d0cf7902c),
            style = MaterialTheme.typography.headlineMedium,
            color = KomorebiTheme.colors.textPrimary,
            fontWeight = FontWeight.Bold
        )
        SettingsSection(context.getString(R.string.setting_text_d587ea90b468)) {
            SettingItem(
                context.getString(R.string.setting_text_2f7aa2ae0041),
                context.getString(R.string.setting_text_8b2de06b1db6 , pref.epgColumnCount),
                Icons.Default.ViewColumn,
                modifier = Modifier
                    .focusRequester(colR)
                    .focusProperties {
                        left = sidebarR; down = hourR; up = FocusRequester.Cancel
                    },
                onClick = { onClick(colR); onEditColumn() }
            )
            SettingItem(
                context.getString(R.string.setting_text_bffbaa045d66),
                context.getString(R.string.setting_text_8198935617b7 , pref.epgVisibleHours),
                Icons.Default.Height,
                modifier = Modifier
                    .focusRequester(hourR)
                    .focusProperties {
                        left = sidebarR; up = colR; down = fontR
                    },
                onClick = { onClick(hourR); onEditHour() }
            )
            SettingItem(
                context.getString(R.string.setting_text_2514ecd6e9d8),
                "${(pref.epgFontSizeScale.toFloat() * 100).toInt()}%",
                Icons.Default.FormatSize,
                modifier = Modifier
                    .focusRequester(fontR)
                    .focusProperties {
                        left = sidebarR; up = hourR; down = FocusRequester.Cancel
                    },
                onClick = { onClick(fontR); onEditFontSize() }
            )
        }
    }
}


@Composable
fun HomeDisplaySettingsContent(
    genre: String,
    pickupTime: String,
    excludePaid: String,
    showExcludePaid: Boolean,
    genreR: FocusRequester,
    timeR: FocusRequester,
    exPaidR: FocusRequester,
    sidebarR: FocusRequester,
    onG: () -> Unit,
    onTime: () -> Unit,
    onToggleExcludePaid: () -> Unit,
    sectionVisibility: com.beeregg2001.komorebi.data.HomeSectionVisibility = com.beeregg2001.komorebi.data.HomeSectionVisibility(),
    sectionRs: List<FocusRequester> = emptyList(),
    onToggleSection: (com.beeregg2001.komorebi.data.HomeSection) -> Unit = {},
    onClick: (FocusRequester) -> Unit
) {
    val context = LocalContext.current
    val homeSections = com.beeregg2001.komorebi.data.HomeSection.entries
    val resolvedSectionRs = if (sectionRs.size == homeSections.size) {
        sectionRs
    } else {
        remember { List(homeSections.size) { FocusRequester() } }
    }
    Column(verticalArrangement = Arrangement.spacedBy(24.dp)) {
        Text(
            context.getString(R.string.appstrings_settings_category_home),
            style = MaterialTheme.typography.headlineMedium,
            color = KomorebiTheme.colors.textPrimary,
            fontWeight = FontWeight.Bold
        )
        SettingsSection(context.getString(R.string.appstrings_settings_section_home_pickup)) {
            SettingItem(
                context.getString(R.string.appstrings_settings_item_pickup_genre),
                genre,
                Icons.Default.AutoAwesome,
                modifier = Modifier
                    .focusRequester(genreR)
                    .focusProperties {
                        left = sidebarR
                        up = FocusRequester.Cancel
                        down = timeR
                    },
                onClick = { onClick(genreR); onG() })
            SettingItem(
                context.getString(R.string.appstrings_settings_item_pickup_time),
                pickupTime,
                Icons.Default.Schedule,
                modifier = Modifier
                    .focusRequester(timeR)
                    .focusProperties {
                        left = sidebarR
                        up = genreR
                        down = if (showExcludePaid) exPaidR else resolvedSectionRs.first()
                    },
                onClick = { onClick(timeR); onTime() })
            if (showExcludePaid) {
                SettingItem(
                    context.getString(R.string.appstrings_settings_item_exclude_paid),
                    excludePaid,
                    Icons.Default.Lock,
                    modifier = Modifier
                        .focusRequester(exPaidR)
                        .focusProperties {
                            left = sidebarR
                            up = timeR
                            down = resolvedSectionRs.first()
                        },
                    onClick = { onClick(exPaidR); onToggleExcludePaid() })
            }
        }
        SettingsSection(context.getString(R.string.setting_text_4431e771638b)) {
            homeSections.forEachIndexed { index, section ->
                val itemR = resolvedSectionRs[index]
                val prevR = if (index == 0) {
                    if (showExcludePaid) exPaidR else timeR
                } else {
                    resolvedSectionRs[index - 1]
                }
                val nextR = if (index == homeSections.lastIndex) {
                    FocusRequester.Cancel
                } else {
                    resolvedSectionRs[index + 1]
                }
                val enabled = sectionVisibility.isEnabled(section)
                SettingItem(
                    title = section.label,
                    value = if (enabled) "ON" else "OFF",
                    icon = if (enabled) Icons.Default.Visibility else Icons.Default.VisibilityOff,
                    modifier = Modifier
                        .focusRequester(itemR)
                        .focusProperties {
                            left = sidebarR
                            up = prevR
                            down = nextR
                        },
                    onClick = { onClick(itemR); onToggleSection(section) },
                )
            }
        }
    }
}

@Composable
fun LauncherSettingsContent(
    showAppsTab: Boolean,
    appColumns: String,
    showAppLabels: Boolean,
    uiSoundEffectsMode: com.beeregg2001.komorebi.common.UiSoundEffectMode,
    focusScrollMode: com.beeregg2001.komorebi.data.FocusScrollMode,
    environment: HomeEnvironment,
    isDefaultHome: Boolean,
    itemRs: List<FocusRequester>,
    sidebarR: FocusRequester,
    onToggleAppsTab: () -> Unit,
    onEditColumns: () -> Unit,
    onToggleAppLabels: () -> Unit,
    onEditUiSoundEffectsMode: () -> Unit,
    onEditFocusScrollMode: () -> Unit,
    onOpenDefaultHomeGuide: () -> Unit,
    onClick: (FocusRequester) -> Unit
) {
    val context = LocalContext.current
    val environmentLabel = when (environment) {
        HomeEnvironment.ANDROID_TV -> "Android TV"
        HomeEnvironment.GOOGLE_TV -> "Google TV"
        HomeEnvironment.UNKNOWN -> context.getString(R.string.setting_text_bc214debd7bf)
    }

    Column(verticalArrangement = Arrangement.spacedBy(24.dp)) {
        Text(
            context.getString(R.string.appstrings_settings_category_launcher),
            style = MaterialTheme.typography.headlineMedium,
            color = KomorebiTheme.colors.textPrimary,
            fontWeight = FontWeight.Bold
        )

        SettingsSection(context.getString(R.string.appstrings_settings_section_launcher_tabs)) {
            SettingItem(
                title = context.getString(R.string.appstrings_settings_item_show_apps_tab),
                value = if (showAppsTab) "ON" else "OFF",
                icon = Icons.Default.Apps,
                modifier = Modifier
                    .focusRequester(itemRs[0])
                    .focusProperties {
                        left = sidebarR
                        up = FocusRequester.Cancel
                        down = itemRs[1]
                    },
                onClick = { onClick(itemRs[0]); onToggleAppsTab() }
            )
        }

        SettingsSection(context.getString(R.string.appstrings_settings_section_launcher_apps)) {
            SettingItem(
                title = context.getString(R.string.appstrings_settings_item_launcher_app_columns),
                value = if (appColumns == "AUTO") context.getString(R.string.appstrings_settings_value_launcher_columns_auto) else context.getString(R.string.setting_text_947afd3fb553 , appColumns),
                icon = Icons.Default.GridView,
                modifier = Modifier
                    .focusRequester(itemRs[1])
                    .focusProperties {
                        left = sidebarR
                        up = itemRs[0]
                        down = itemRs[2]
                    },
                onClick = { onClick(itemRs[1]); onEditColumns() }
            )
            SettingItem(
                title = context.getString(R.string.appstrings_settings_item_launcher_app_labels),
                value = if (showAppLabels) "ON" else "OFF",
                icon = Icons.Default.TextFields,
                modifier = Modifier
                    .focusRequester(itemRs[2])
                    .focusProperties {
                        left = sidebarR
                        up = itemRs[1]
                        down = itemRs[3]
                    },
                onClick = { onClick(itemRs[2]); onToggleAppLabels() }
            )
        }

        SettingsSection(context.getString(R.string.appstrings_settings_section_launcher_default_home)) {
            SettingItem(
                title = context.getString(R.string.appstrings_settings_item_default_home),
                value = "$environmentLabel / " + (if (isDefaultHome) context.getString(R.string.appstrings_settings_value_default_home_on) else context.getString(R.string.appstrings_settings_value_default_home_off)),
                icon = Icons.Default.Home,
                modifier = Modifier
                    .focusRequester(itemRs[3])
                    .focusProperties {
                        left = sidebarR
                        up = itemRs[2]
                        down = itemRs[4]
                    },
                onClick = { onClick(itemRs[3]); onOpenDefaultHomeGuide() }
            )
        }

        SettingsSection(context.getString(R.string.setting_text_31a57ed47ba0)) {
            SettingItem(
                title = context.getString(R.string.setting_text_72eaf9a5311f),
                value = uiSoundEffectsMode.label,
                icon = Icons.AutoMirrored.Filled.VolumeUp,
                modifier = Modifier
                    .focusRequester(itemRs[4])
                    .focusProperties {
                        left = sidebarR
                        up = itemRs[3]
                        down = itemRs[5]
                    },
                onClick = { onClick(itemRs[4]); onEditUiSoundEffectsMode() }
            )
            SettingItem(
                title = context.getString(R.string.setting_text_308e24f45c96),
                value = focusScrollMode.label,
                icon = Icons.Default.SwapVert,
                modifier = Modifier
                    .focusRequester(itemRs[5])
                    .focusProperties {
                        left = sidebarR
                        up = itemRs[4]
                        down = FocusRequester.Cancel
                    },
                onClick = { onClick(itemRs[5]); onEditFocusScrollMode() }
            )
        }
    }
}

@RequiresApi(Build.VERSION_CODES.O)
@Composable
fun DisplaySettingsContent(
    isDarkMode: Boolean,
    themeSeason: String,
    preferences: SettingPreferences,
    modeR: FocusRequester,
    backR: FocusRequester,
    colorR: FocusRequester,
    timeFormatR: FocusRequester,
    hideSubChannelsR: FocusRequester,
    sidebarR: FocusRequester,
    onMode: () -> Unit,
    onColor: () -> Unit,
    onEditTimeFormat: () -> Unit,
    onToggleHideSubChannels: () -> Unit,
    screensaverEnabled: Boolean,
    screensaverTimeoutMinutes: Int,
    screensaverPlayerTimeoutMinutes: Int,
    screensaverPlayerStyle: String,
    playerEndSleepMinutes: Int,
    screensaverIntervalSeconds: Int,
    screensaverTransition: String,
    screensaverImageCount: Int,
    screensaverEnabledR: FocusRequester,
    screensaverTimeoutR: FocusRequester,
    screensaverPlayerTimeoutR: FocusRequester,
    screensaverPlayerStyleR: FocusRequester,
    playerEndSleepR: FocusRequester,
    screensaverIntervalR: FocusRequester,
    screensaverTransitionR: FocusRequester,
    screensaverImagesR: FocusRequester,
    screensaverPreviewR: FocusRequester,
    onToggleScreensaver: () -> Unit,
    onCycleScreensaverTimeout: () -> Unit,
    onCycleScreensaverPlayerTimeout: () -> Unit,
    onCycleScreensaverPlayerStyle: () -> Unit,
    onCyclePlayerEndSleep: () -> Unit,
    onCycleScreensaverInterval: () -> Unit,
    onCycleScreensaverTransition: () -> Unit,
    onPickScreensaverImages: () -> Unit,
    onPreviewScreensaver: () -> Unit,
    onClick: (FocusRequester) -> Unit,
    screensaverPlayerPreviewR: FocusRequester? = null,
    onPreviewScreensaverPlayer: () -> Unit = {},
    screensaverShowUpcoming: Boolean = false,
    screensaverUpcomingR: FocusRequester? = null,
    onToggleScreensaverUpcoming: () -> Unit = {},
    screensaverGalleryR: FocusRequester? = null,
    onShowScreensaverGallery: () -> Unit = {},
    playerClockModeR: FocusRequester? = null,
    onEditPlayerClockMode: () -> Unit = {},
    liveProgramTransitionR: FocusRequester? = null,
    onToggleLiveProgramTransition: () -> Unit = {},
    screensaverWebUploadR: FocusRequester? = null,
    onOpenScreensaverWebUpload: () -> Unit = {},
    screensaverSleepMinutes: Int = 0,
    onCycleScreensaverSleep: () -> Unit = {},
    noSignalAllowSleep: Boolean = false,
    onToggleNoSignalAllowSleep: () -> Unit = {},
) {
    val context = LocalContext.current
    val isTimeLinked = themeSeason == "KOMOREBI" || themeSeason == "KYLE"
    val clockR = playerClockModeR ?: remember { FocusRequester() }
    val transitionR = liveProgramTransitionR ?: remember { FocusRequester() }
    val upcomingR = screensaverUpcomingR ?: remember { FocusRequester() }
    val galleryR = screensaverGalleryR ?: remember { FocusRequester() }
    val webUploadR = screensaverWebUploadR ?: remember { FocusRequester() }
    val playerPreviewR = screensaverPlayerPreviewR ?: remember { FocusRequester() }
    val screensaverSleepR = remember { FocusRequester() }
    val noSignalSleepR = remember { FocusRequester() }
    val baseThemeLabel =
        if (isTimeLinked) context.getString(R.string.setting_text_e45e4c9b21c1) else if (!isDarkMode) context.getString(R.string.appstrings_settings_value_theme_dark) else context.getString(R.string.appstrings_settings_value_theme_light)

    var currentTime by remember { mutableStateOf(LocalTime.now()) }
    LaunchedEffect(Unit) {
        while (isActive) {
            delay(60000)
            currentTime = LocalTime.now()
        }
    }

    val hour = currentTime.hour
    val timeZoneName = when {
        hour in 5..8 -> "MORNING"
        hour in 9..15 -> "DAY"
        hour in 16..18 -> "EVENING"
        else -> "NIGHT"
    }

    val colorSettingTitle =
        if (isTimeLinked) context.getString(R.string.setting_text_2f1bd5c9c225) else context.getString(R.string.appstrings_settings_item_theme_color)
    val detailThemeLabel = if (isTimeLinked) {
        when (themeSeason) {
            "KOMOREBI" -> when (timeZoneName) {
                "MORNING" -> context.getString(R.string.setting_text_7a9deda035a1)
                "DAY" -> context.getString(R.string.setting_text_251daae05f2f)
                "EVENING" -> context.getString(R.string.setting_text_6cc3561f3aa0)
                else -> context.getString(R.string.setting_text_946070fabdff)
            }

            "KYLE" -> when (timeZoneName) {
                "MORNING" -> context.getString(R.string.setting_text_df54c4ff97c2)
                "DAY" -> context.getString(R.string.setting_text_a576b9fed3ab)
                "EVENING" -> context.getString(R.string.setting_text_54ff30c48978)
                else -> context.getString(R.string.setting_text_cf0bcb494732)
            }

            else -> themeSeason
        }
    } else {
        when (themeSeason) {
            "SPRING" -> context.getString(R.string.appstrings_settings_value_season_spring)
            "SUMMER" -> context.getString(R.string.appstrings_settings_value_season_summer)
            "AUTUMN" -> context.getString(R.string.appstrings_settings_value_season_autumn)
            "WINTER" -> context.getString(R.string.appstrings_settings_value_season_winter)
            "BLUE" -> context.getString(R.string.appstrings_settings_value_season_blue)
            "KOMOREBI_DAY" -> context.getString(R.string.setting_text_251daae05f2f)
            "KOMOREBI_NIGHT" -> context.getString(R.string.setting_text_946070fabdff)
            "KYLE_DAY" -> context.getString(R.string.setting_text_a576b9fed3ab)
            "KYLE_NIGHT" -> context.getString(R.string.setting_text_c5cea2421f76)
            else -> context.getString(R.string.appstrings_settings_value_season_default)
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(24.dp)) {
        Text(
            context.getString(R.string.appstrings_settings_category_display),
            style = MaterialTheme.typography.headlineMedium,
            color = KomorebiTheme.colors.textPrimary,
            fontWeight = FontWeight.Bold
        )
        SettingsSection(context.getString(R.string.appstrings_settings_section_theme)) {
            SettingItem(
                context.getString(R.string.appstrings_settings_item_base_theme),
                baseThemeLabel,
                Icons.Default.Brightness4,
                modifier = Modifier
                    .focusRequester(modeR)
                    .focusProperties {
                        left = sidebarR
                        up = backR
                        down = colorR
                    },
                onClick = { onClick(modeR); onMode() })

            SettingItem(
                colorSettingTitle,
                detailThemeLabel,
                Icons.Default.ColorLens,
                modifier = Modifier
                    .focusRequester(colorR)
                    .focusProperties {
                        left = sidebarR
                        up = modeR
                        down = timeFormatR
                    },
                onClick = { onClick(colorR); onColor() })
        }
        SettingsSection(context.getString(R.string.appstrings_settings_section_ui_custom)) {
            SettingItem(
                context.getString(R.string.setting_text_9a9524297949),
                when (preferences.timeFormat) {
                    "12H" -> context.getString(R.string.setting_text_393eb3dffcff)
                    "28H" -> context.getString(R.string.setting_text_85e16b58f88f)
                    else -> context.getString(R.string.setting_text_ec4489865702)
                },
                Icons.Default.Schedule,
                modifier = Modifier
                    .focusRequester(timeFormatR)
                    .focusProperties {
                        left = sidebarR
                        up = colorR
                        down = clockR
                    },
                onClick = { onClick(timeFormatR); onEditTimeFormat() })

            SettingItem(
                context.getString(R.string.setting_text_0ff461ab9eda), preferences.playerClockMode.label, Icons.Default.Schedule,
                modifier = Modifier.focusRequester(clockR).focusProperties {
                    left = sidebarR; up = timeFormatR; down = transitionR
                },
                onClick = { onClick(clockR); onEditPlayerClockMode() },
            )

            SettingItem(
                title = context.getString(R.string.setting_text_5f4fc8e939cf),
                value = if (preferences.showLiveProgramTransitionTitle) "ON" else "OFF",
                icon = Icons.Default.LiveTv,
                modifier = Modifier.focusRequester(transitionR).focusProperties {
                    left = sidebarR; up = clockR; down = hideSubChannelsR
                },
                onClick = { onClick(transitionR); onToggleLiveProgramTransition() },
            )

            SettingItem(
                title = context.getString(R.string.setting_text_7dd77226bddd),
                value = if (preferences.hideSubChannels) "ON" else "OFF",
                icon = Icons.Default.FilterListOff,
                modifier = Modifier
                    .focusRequester(hideSubChannelsR)
                    .focusProperties {
                        left = sidebarR
                        up = transitionR
                        down = screensaverEnabledR
                    },
                onClick = { onClick(hideSubChannelsR); onToggleHideSubChannels() }
            )
        }
        var screensaverDetailsExpanded by remember { mutableStateOf(false) }
        val screensaverDetailsToggleR = remember { FocusRequester() }
        SettingsSection(context.getString(R.string.setting_text_9939557c2b12)) {
            SettingItem(
                context.getString(R.string.setting_text_6aab7b1ae702),
                if (screensaverEnabled) "ON" else "OFF",
                Icons.Default.PhotoLibrary,
                modifier = Modifier.focusRequester(screensaverEnabledR).focusProperties {
                    left = sidebarR; up = hideSubChannelsR; down = screensaverDetailsToggleR
                },
                onClick = { onClick(screensaverEnabledR); onToggleScreensaver() }
            )
            SettingExpandRow(
                title = context.getString(R.string.setting_text_e130e7719587),
                summary = context.getString(R.string.setting_text_c638104578cd , screensaverImageCount),
                expanded = screensaverDetailsExpanded,
                requester = screensaverDetailsToggleR,
                sidebarR = sidebarR,
                upR = screensaverEnabledR,
                downR = if (screensaverDetailsExpanded) screensaverTimeoutR else FocusRequester.Cancel,
                onClick = onClick,
                onToggle = { screensaverDetailsExpanded = !screensaverDetailsExpanded },
            )
            if (screensaverDetailsExpanded) {
            SettingItem(
                context.getString(R.string.setting_text_89cbef65842b),
                context.getString(R.string.setting_text_d9f20d643626 , screensaverTimeoutMinutes),
                Icons.Default.Timer,
                modifier = Modifier.focusRequester(screensaverTimeoutR).focusProperties {
                    left = sidebarR; up = screensaverDetailsToggleR; down = screensaverPlayerTimeoutR
                },
                onClick = { onClick(screensaverTimeoutR); onCycleScreensaverTimeout() }
            )
            SettingItem(
                context.getString(R.string.setting_text_93e9a59c9879),
                context.getString(R.string.setting_text_04d952386b77 , screensaverPlayerTimeoutMinutes),
                Icons.Default.PauseCircle,
                modifier = Modifier.focusRequester(screensaverPlayerTimeoutR).focusProperties {
                    left = sidebarR; up = screensaverTimeoutR; down = screensaverPlayerStyleR
                },
                onClick = { onClick(screensaverPlayerTimeoutR); onCycleScreensaverPlayerTimeout() }
            )
            SettingItem(
                context.getString(R.string.setting_text_cc462299dc51),
                if (screensaverPlayerStyle == "PLAYER") context.getString(R.string.setting_text_498c2c5fa8a5) else context.getString(R.string.setting_text_9939557c2b12),
                Icons.Default.PictureInPicture,
                modifier = Modifier.focusRequester(screensaverPlayerStyleR).focusProperties {
                    left = sidebarR; up = screensaverPlayerTimeoutR; down = playerEndSleepR
                },
                onClick = { onClick(screensaverPlayerStyleR); onCycleScreensaverPlayerStyle() }
            )
            SettingItem(
                context.getString(R.string.setting_text_b20afc3127a4),
                if (playerEndSleepMinutes == 0) context.getString(R.string.setting_text_11cbd2b8f7fd) else context.getString(R.string.setting_text_b115c225ce1d , playerEndSleepMinutes),
                Icons.Default.Bedtime,
                modifier = Modifier.focusRequester(playerEndSleepR).focusProperties {
                    left = sidebarR; up = screensaverPlayerStyleR; down = screensaverSleepR
                },
                onClick = { onClick(playerEndSleepR); onCyclePlayerEndSleep() }
            )
            Text(
                context.getString(R.string.setting_text_fd41a1abcd95),
                style = MaterialTheme.typography.bodySmall,
                color = KomorebiTheme.colors.textSecondary,
            )
            SettingItem(
                context.getString(R.string.setting_text_9120c415cae0),
                if (screensaverSleepMinutes == 0) context.getString(R.string.setting_text_24cbca46f5a6) else context.getString(R.string.setting_text_e005b0dc6b30 , screensaverSleepMinutes),
                Icons.Default.Bedtime,
                modifier = Modifier.focusRequester(screensaverSleepR).focusProperties {
                    left = sidebarR; up = playerEndSleepR; down = noSignalSleepR
                },
                onClick = { onClick(screensaverSleepR); onCycleScreensaverSleep() }
            )
            SettingItem(
                context.getString(R.string.setting_text_8ca0f75f63c2),
                if (noSignalAllowSleep) "ON" else "OFF",
                Icons.Default.Bedtime,
                modifier = Modifier.focusRequester(noSignalSleepR).focusProperties {
                    left = sidebarR; up = screensaverSleepR; down = screensaverIntervalR
                },
                onClick = { onClick(noSignalSleepR); onToggleNoSignalAllowSleep() }
            )
            Text(
                context.getString(R.string.setting_text_9d1b2b05ca72),
                style = MaterialTheme.typography.bodySmall,
                color = KomorebiTheme.colors.textSecondary,
            )
            SettingItem(
                context.getString(R.string.setting_text_90a14c89a9d3),
                context.getString(R.string.setting_text_1b410324fa23 , screensaverIntervalSeconds),
                Icons.Default.Slideshow,
                modifier = Modifier.focusRequester(screensaverIntervalR).focusProperties {
                    left = sidebarR; up = noSignalSleepR; down = screensaverTransitionR
                },
                onClick = { onClick(screensaverIntervalR); onCycleScreensaverInterval() }
            )
            SettingItem(
                context.getString(R.string.setting_text_d05a21f4b004),
                when (screensaverTransition) { "FADE" -> context.getString(R.string.setting_text_da1c4de254de); "SLIDE" -> context.getString(R.string.setting_text_188ee1a79ef2); else -> context.getString(R.string.setting_text_1a2e920ba7c6) },
                Icons.Default.Transform,
                modifier = Modifier.focusRequester(screensaverTransitionR).focusProperties {
                    left = sidebarR; up = screensaverIntervalR; down = screensaverImagesR
                },
                onClick = { onClick(screensaverTransitionR); onCycleScreensaverTransition() }
            )
            SettingItem(
                context.getString(R.string.setting_text_933a747ff7c9),
                if (screensaverImageCount == 0) context.getString(R.string.setting_text_ac6c17d04a83) else context.getString(R.string.setting_text_93b78c3891a6 , screensaverImageCount),
                Icons.Default.AddPhotoAlternate,
                modifier = Modifier.focusRequester(screensaverImagesR).focusProperties {
                    left = sidebarR; up = screensaverTransitionR; down = webUploadR
                },
                onClick = { onClick(screensaverImagesR); onPickScreensaverImages() }
            )
            SettingItem(
                context.getString(R.string.setting_text_ac291faba0c9),
                if (screensaverImageCount == 0) context.getString(R.string.setting_text_071074d77fdf) else context.getString(R.string.setting_text_3c4cf25f1dc7 , screensaverImageCount),
                Icons.Default.QrCode,
                modifier = Modifier.focusRequester(webUploadR).focusProperties {
                    left = sidebarR; up = screensaverImagesR; down = galleryR
                },
                onClick = { onClick(webUploadR); onOpenScreensaverWebUpload() }
            )
            SettingItem(
                context.getString(R.string.setting_text_bccf149eccef),
                context.getString(R.string.setting_text_93b78c3891a6 , screensaverImageCount),
                Icons.Default.PhotoLibrary,
                modifier = Modifier.focusRequester(galleryR).focusProperties {
                    left = sidebarR; up = webUploadR; down = upcomingR
                },
                onClick = { onClick(galleryR); onShowScreensaverGallery() }
            )
            SettingItem(
                context.getString(R.string.setting_text_a6e86d336aa4),
                if (screensaverShowUpcoming) "ON" else "OFF",
                Icons.Default.Event,
                modifier = Modifier.focusRequester(upcomingR).focusProperties {
                    left = sidebarR; up = galleryR; down = screensaverPreviewR
                },
                onClick = { onClick(upcomingR); onToggleScreensaverUpcoming() }
            )
            SettingItem(
                context.getString(R.string.setting_text_feb4b598e87e),
                context.getString(R.string.setting_text_9561912c3e5d),
                Icons.Default.Preview,
                modifier = Modifier.focusRequester(screensaverPreviewR).focusProperties {
                    left = sidebarR; up = upcomingR; down = playerPreviewR
                },
                onClick = { onClick(screensaverPreviewR); onPreviewScreensaver() }
            )
            SettingItem(
                context.getString(R.string.setting_text_842709a49272),
                if (screensaverPlayerStyle == "PLAYER") context.getString(R.string.setting_text_498c2c5fa8a5) else context.getString(R.string.setting_text_9939557c2b12),
                Icons.Default.PauseCircle,
                modifier = Modifier.focusRequester(playerPreviewR).focusProperties {
                    left = sidebarR; up = screensaverPreviewR; down = FocusRequester.Cancel
                },
                onClick = { onClick(playerPreviewR); onPreviewScreensaverPlayer() }
            )
            }
        }
    }
}

@Composable
fun CommentSettingsContent(
    def: String,
    speed: String,
    size: String,
    opacity: String,
    max: String,
    layerOrder: String,
    commentEngine: String,
    onLayer: () -> Unit,
    onEngine: () -> Unit,
    onEdit: (String, String) -> Unit,
    onT: () -> Unit,
    defR: FocusRequester,
    spR: FocusRequester,
    szR: FocusRequester,
    opR: FocusRequester,
    mxR: FocusRequester,
    layerR: FocusRequester,
    engineR: FocusRequester,
    sidebarR: FocusRequester,
    onClick: (FocusRequester) -> Unit
) {
    val context = LocalContext.current
    Column(verticalArrangement = Arrangement.spacedBy(24.dp)) {
        Text(
            context.getString(R.string.appstrings_settings_category_comment),
            style = MaterialTheme.typography.headlineMedium,
            color = KomorebiTheme.colors.textPrimary,
            fontWeight = FontWeight.Bold
        )
        SettingsSection(context.getString(R.string.appstrings_settings_section_comment_display)) {
            SettingItem(
                context.getString(R.string.appstrings_settings_item_default_display),
                def,
                Icons.Default.Visibility,
                modifier = Modifier
                    .focusRequester(defR)
                    .focusProperties {
                        left = sidebarR
                        up = FocusRequester.Cancel
                        down = spR
                    },
                onClick = { onClick(defR); onT() })
            SettingItem(
                context.getString(R.string.appstrings_settings_item_comment_speed),
                "${speed}x",
                Icons.Default.Speed,
                modifier = Modifier
                    .focusRequester(spR)
                    .focusProperties {
                        left = sidebarR
                        up = defR
                        down = szR
                    },
                onClick = {
                    onClick(spR); onEdit(
                    context.getString(R.string.appstrings_settings_input_comment_speed),
                    speed
                )
                })
            SettingItem(
                context.getString(R.string.appstrings_settings_item_comment_size),
                "${size}x",
                Icons.Default.TextFormat,
                modifier = Modifier
                    .focusRequester(szR)
                    .focusProperties {
                        left = sidebarR
                        up = spR
                        down = opR
                    },
                onClick = {
                    onClick(szR); onEdit(
                    context.getString(R.string.appstrings_settings_input_comment_size),
                    size
                )
                })
            SettingItem(
                context.getString(R.string.appstrings_settings_item_comment_opacity),
                opacity,
                Icons.Default.Opacity,
                modifier = Modifier
                    .focusRequester(opR)
                    .focusProperties {
                        left = sidebarR
                        up = szR
                        down = mxR
                    },
                onClick = {
                    onClick(opR); onEdit(
                    context.getString(R.string.appstrings_settings_input_comment_opacity),
                    opacity
                )
                })
            SettingItem(
                context.getString(R.string.appstrings_settings_item_comment_max_lines),
                max,
                Icons.Default.VerticalAlignTop,
                modifier = Modifier
                    .focusRequester(mxR)
                    .focusProperties {
                        left = sidebarR
                        up = opR
                        down = layerR
                    },
                onClick = {
                    onClick(mxR); onEdit(
                    context.getString(R.string.appstrings_settings_input_comment_max_lines),
                    max
                )
                })
        }
        SettingsSection(context.getString(R.string.appstrings_settings_section_comment_layer)) {
            SettingItem(
                context.getString(R.string.appstrings_settings_item_subtitle_comment_layer),
                if (layerOrder == "CommentOnTop") context.getString(R.string.appstrings_dialog_layer_comment_top) else context.getString(R.string.appstrings_dialog_layer_subtitle_top),
                Icons.Default.Layers,
                modifier = Modifier.focusRequester(layerR).focusProperties {
                    left = sidebarR
                    up = mxR
                    down = engineR
                },
                onClick = { onClick(layerR); onLayer() },
            )
            SettingItem(
                context.getString(R.string.appstrings_settings_item_comment_engine),
                when {
                    commentEngine.equals("DFM", ignoreCase = true) -> context.getString(R.string.appstrings_dialog_comment_engine_dfm)
                    commentEngine.equals("GLES", ignoreCase = true) -> context.getString(R.string.appstrings_dialog_comment_engine_gles)
                    else -> context.getString(R.string.appstrings_dialog_comment_engine_dfm_hardware)
                },
                Icons.Default.Memory,
                modifier = Modifier
                    .upgradeSpotlightTarget(UpgradeTourTargetId.COMMENT_ENGINE_SETTING)
                    .focusRequester(engineR).focusProperties {
                    left = sidebarR
                    up = layerR
                    down = FocusRequester.Cancel
                },
                onClick = { onClick(engineR); onEngine() },
            )
        }
    }
}

@Composable
fun CacheManagementContent(
    onClearAll: () -> Unit,
    onClearChannelLogo: () -> Unit,
    onClearThumbnail: () -> Unit,
    onClearEpg: () -> Unit,
    onClearRecording: () -> Unit,
    onClearProfileAvatars: () -> Unit = {},
    onClearChannelHistory: () -> Unit,
    onClearWatchHistory: () -> Unit,
    allR: FocusRequester,
    logoR: FocusRequester,
    thumbR: FocusRequester,
    epgR: FocusRequester,
    recordingR: FocusRequester,
    profileAvatarR: FocusRequester = remember { FocusRequester() },
    channelHistoryR: FocusRequester,
    watchHistoryR: FocusRequester,
    sidebarR: FocusRequester,
    onClick: (FocusRequester) -> Unit
) {
    val context = LocalContext.current
    Column(verticalArrangement = Arrangement.spacedBy(24.dp)) {
        var individualExpanded by remember { mutableStateOf(false) }
        val individualToggleR = remember { FocusRequester() }

        Text(
            context.getString(R.string.appstrings_settings_category_cache),
            style = MaterialTheme.typography.headlineMedium,
            color = KomorebiTheme.colors.textPrimary,
            fontWeight = FontWeight.Bold
        )

        SettingsSection(context.getString(R.string.setting_text_956f194aea14)) {
            SettingItem(
                title = context.getString(R.string.setting_text_a87bd5d425f2),
                value = "",
                icon = Icons.Default.DeleteSweep,
                modifier = Modifier
                    .focusRequester(allR)
                    .focusProperties {
                        left = sidebarR
                        up = FocusRequester.Cancel
                        down = individualToggleR
                    },
                onClick = { onClick(allR); onClearAll() }
            )
        }

        SettingsSection(context.getString(R.string.setting_text_c71e11bc6e89)) {
            SettingExpandRow(
                title = context.getString(R.string.setting_text_dadeeec5fbbe),
                summary = context.getString(R.string.setting_text_fd77652a786c),
                expanded = individualExpanded,
                requester = individualToggleR,
                sidebarR = sidebarR,
                upR = allR,
                downR = if (individualExpanded) logoR else channelHistoryR,
                onClick = onClick,
                onToggle = { individualExpanded = !individualExpanded },
            )
            if (individualExpanded) {
                SettingItem(
                    title = context.getString(R.string.setting_text_492e4a274d76),
                    value = "",
                    icon = Icons.Default.LiveTv,
                    modifier = Modifier
                        .focusRequester(logoR)
                        .focusProperties {
                            left = sidebarR
                            up = individualToggleR
                            down = thumbR
                        },
                    onClick = { onClick(logoR); onClearChannelLogo() }
                )
                SettingItem(
                    title = context.getString(R.string.setting_text_60c40a3da51c),
                    value = "",
                    icon = Icons.Default.Image,
                    modifier = Modifier
                        .focusRequester(thumbR)
                        .focusProperties {
                            left = sidebarR
                            up = logoR
                            down = epgR
                        },
                    onClick = { onClick(thumbR); onClearThumbnail() }
                )
                SettingItem(
                    title = context.getString(R.string.setting_text_ac015df5fdf7),
                    value = "",
                    icon = Icons.Default.GridOn,
                    modifier = Modifier
                        .focusRequester(epgR)
                        .focusProperties {
                            left = sidebarR
                            up = thumbR
                            down = recordingR
                        },
                    onClick = { onClick(epgR); onClearEpg() }
                )
                SettingItem(
                    title = context.getString(R.string.setting_text_65aa72b2662e),
                    value = "",
                    icon = Icons.Default.VideoLibrary,
                    modifier = Modifier
                        .focusRequester(recordingR)
                        .focusProperties {
                            left = sidebarR
                            up = epgR
                            down = profileAvatarR
                        },
                    onClick = { onClick(recordingR); onClearRecording() }
                )
                SettingItem(
                    title = context.getString(R.string.setting_cache_clear_profile_avatar_title),
                    value = "",
                    icon = Icons.Default.AccountCircle,
                    modifier = Modifier
                        .focusRequester(profileAvatarR)
                        .focusProperties {
                            left = sidebarR
                            up = recordingR
                            down = channelHistoryR
                        },
                    onClick = { onClick(profileAvatarR); onClearProfileAvatars() }
                )
            }
        }

        SettingsSection(context.getString(R.string.appstrings_settings_section_history)) {
            SettingItem(
                context.getString(R.string.appstrings_settings_item_clear_channel_history),
                "",
                Icons.Default.History,
                modifier = Modifier
                    .focusRequester(channelHistoryR)
                    .focusProperties {
                        left = sidebarR
                        up = if (individualExpanded) profileAvatarR else individualToggleR
                        down = watchHistoryR
                    },
                onClick = { onClick(channelHistoryR); onClearChannelHistory() })
            SettingItem(
                context.getString(R.string.appstrings_settings_item_clear_watch_history),
                "",
                Icons.Default.DeleteSweep,
                modifier = Modifier
                    .focusRequester(watchHistoryR)
                    .focusProperties {
                        left = sidebarR
                        up = channelHistoryR
                        down = FocusRequester.Cancel
                    },
                onClick = { onClick(watchHistoryR); onClearWatchHistory() })
        }
    }
}

@Composable
fun AppInfoContent(
    receiveBetaUpdates: Boolean,
    debugMenuEnabled: Boolean = false,
    updateState: com.beeregg2001.komorebi.util.UpdateState,
    onToggleBetaUpdates: (Boolean) -> Unit,
    onUnlockDebugMenu: () -> Unit = {},
    onCheckUpdates: () -> Unit,
    onScrollToTop: () -> Unit,
    onShowProject: () -> Unit,
    onShowLicenses: () -> Unit,
    onCapabilities: () -> Unit,
    onOpenWhatsNew: () -> Unit = {},
    onRestartApp: () -> Unit = {},
    capabilityR: FocusRequester,
    versionR: FocusRequester,
    whatsNewR: FocusRequester = remember { FocusRequester() },
    betaR: FocusRequester,
    checkR: FocusRequester,
    projectR: FocusRequester,
    licR: FocusRequester,
    restartR: FocusRequester = remember { FocusRequester() },
    sidebarR: FocusRequester,
    onClick: (FocusRequester) -> Unit
) {
    val colors = KomorebiTheme.colors
    val context = LocalContext.current
    var updateRequested by remember { mutableStateOf(false) }
    var lastFocusedRow by remember { mutableStateOf<FocusRequester?>(null) }
    AppInfoFocusReturnEffect(updateState, checkR, updateRequested, lastFocusedRow)

    var versionPresses by remember { mutableIntStateOf(0) }
    var onFire by remember { mutableStateOf(false) }
    var debugPresses by remember { mutableIntStateOf(0) }

    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier.size(176.dp),
            contentAlignment = Alignment.Center
        ) {
            if (onFire) {
                val flamePulse by rememberInfiniteTransition(label = "hono").animateFloat(
                    initialValue = 1f,
                    targetValue = 1.18f,
                    animationSpec = infiniteRepeatable(
                        animation = tween(620, easing = FastOutSlowInEasing),
                        repeatMode = RepeatMode.Reverse
                    ),
                    label = "honoPulse"
                )
                Icon(
                    imageVector = Icons.Default.LocalFireDepartment,
                    contentDescription = null,
                    tint = Color(0xFFFF7A00),
                    modifier = Modifier
                        .size(128.dp)
                        .graphicsLayer {
                            scaleX = flamePulse
                            scaleY = flamePulse
                        }
                )
            } else {
                HonorebiMark(
                    contentDescription = "Honorebi",
                    modifier = Modifier.size(112.dp)
                )
            }
        }

        Text(
            "Honorebi",
            style = MaterialTheme.typography.displayMedium,
            color = KomorebiTheme.colors.textPrimary,
            fontWeight = FontWeight.Bold
        )
        Spacer(Modifier.height(20.dp))

        SettingItem(
            title = "Version",
            value = BuildConfig.VERSION_NAME,
            icon = Icons.Default.Info,
            modifier = Modifier
                .width(420.dp)
                .focusRequester(versionR).onFocusChanged { if (it.isFocused) lastFocusedRow = versionR }
                .onPreviewKeyEvent { event ->
                    if (event.key == Key.DirectionUp) {
                        if (event.type == KeyEventType.KeyDown) onScrollToTop()
                        true
                    } else {
                        false
                    }
                }
                .focusProperties {
                    left = sidebarR
                    up = FocusRequester.Cancel
                    down = whatsNewR
                },
            onClick = {
                onClick(versionR)
                if (!onFire) {
                    versionPresses += 1
                    when (versionPresses) {
                        4 -> Toast.makeText(context, "🔥🔥🔥🔥", Toast.LENGTH_SHORT).show()
                        5 -> onFire = true
                    }
                } else {
                    if (!debugMenuEnabled) {
                        debugPresses += 1
                        if (debugPresses >= 2) {
                            onUnlockDebugMenu()
                            Toast.makeText(context, context.getString(R.string.setting_text_c6d96e755ab3), Toast.LENGTH_SHORT).show()
                        }
                    } else {
                        Toast.makeText(context, context.getString(R.string.setting_text_3ec21ea74bbe), Toast.LENGTH_SHORT).show()
                    }
                }
            }
        )

        Spacer(Modifier.height(12.dp))
        SettingItem(
            title = "What's New",
            value = context.getString(R.string.setting_text_8e53890536bf),
            icon = Icons.Default.AutoAwesome,
            modifier = Modifier
                .width(420.dp)
                .focusRequester(whatsNewR)
                .onFocusChanged { if (it.isFocused) lastFocusedRow = whatsNewR }
                .focusProperties {
                    left = sidebarR
                    up = versionR
                    down = betaR
                },
            onClick = { onClick(whatsNewR); onOpenWhatsNew() }
        )

        Spacer(Modifier.height(12.dp))
        SettingItem(
            title = context.getString(R.string.setting_text_faec4d714e44),
            value = if (receiveBetaUpdates) "ON" else "OFF",
            icon = Icons.Default.SystemUpdate,
            modifier = Modifier.width(420.dp).focusRequester(betaR).onFocusChanged { if (it.isFocused) lastFocusedRow = betaR }.focusProperties {
                left = sidebarR
                up = whatsNewR
                down = checkR
            },
            onClick = { onClick(betaR); onToggleBetaUpdates(!receiveBetaUpdates) }
        )
        Spacer(Modifier.height(12.dp))
        val checkValue = when (updateState) {
            is com.beeregg2001.komorebi.util.UpdateState.Checking -> context.getString(R.string.setting_text_03fc655d6daf)
            is com.beeregg2001.komorebi.util.UpdateState.UpToDate -> context.getString(R.string.setting_text_10e6fbef0c2d)
            is com.beeregg2001.komorebi.util.UpdateState.UpdateAvailable -> context.getString(R.string.setting_text_a0388a116647)
            is com.beeregg2001.komorebi.util.UpdateState.Installing -> context.getString(R.string.setting_text_1d60be741277)
            is com.beeregg2001.komorebi.util.UpdateState.AwaitingInstallConfirmation -> context.getString(R.string.setting_text_93db3844ad11)
            is com.beeregg2001.komorebi.util.UpdateState.Cancelled -> context.getString(R.string.setting_text_1ee4d285e1fc)
            else -> context.getString(R.string.setting_text_8ac888c7718d)
        }
        SettingItem(
            title = context.getString(R.string.setting_text_60be28182169),
            value = checkValue,
            icon = Icons.Default.Refresh,
            modifier = Modifier.width(420.dp).focusRequester(checkR).onFocusChanged { if (it.isFocused) lastFocusedRow = checkR }.focusProperties {
                left = sidebarR
                up = betaR
                down = capabilityR
            },
            onClick = {
                if (updateState !is com.beeregg2001.komorebi.util.UpdateState.Checking &&
                    updateState !is com.beeregg2001.komorebi.util.UpdateState.Downloading &&
                    updateState !is com.beeregg2001.komorebi.util.UpdateState.ReadyToInstall &&
                    updateState !is com.beeregg2001.komorebi.util.UpdateState.AwaitingInstallConfirmation &&
                    updateState !is com.beeregg2001.komorebi.util.UpdateState.Installing) {
                    updateRequested = true
                    onClick(checkR)
                    onCheckUpdates()
                }
            }
        )
        val updateError = (updateState as? com.beeregg2001.komorebi.util.UpdateState.Error)?.message
        if (updateError != null) {
            Spacer(Modifier.height(8.dp))
            Text(updateError, modifier = Modifier.width(420.dp), color = Color(0xFFE53935), style = MaterialTheme.typography.bodySmall)
        }

        Spacer(Modifier.height(24.dp))
        SettingItem(
            title = context.getString(R.string.setting_text_3d47d39253a9),
            value = "",
            icon = Icons.Default.Memory,
            modifier = Modifier.width(420.dp).focusRequester(capabilityR).onFocusChanged { if (it.isFocused) lastFocusedRow = capabilityR }.focusProperties {
                left = sidebarR
                up = checkR
                down = projectR
            },
            onClick = { onClick(capabilityR); onCapabilities() }
        )
        Spacer(Modifier.height(24.dp))

        SettingItem(
            context.getString(R.string.appstrings_settings_item_project_github),
            "",
            Icons.Default.Code,
            modifier = Modifier
                .width(420.dp)
                .focusRequester(projectR).onFocusChanged { if (it.isFocused) lastFocusedRow = projectR }
                .focusProperties {
                    left = sidebarR
                    up = capabilityR
                    down = licR
                },
            onClick = { onClick(projectR); onShowProject() })

        Spacer(Modifier.height(12.dp))

        SettingItem(
            context.getString(R.string.appstrings_settings_item_oss_licenses),
            "",
            Icons.Default.Info,
            modifier = Modifier
                .width(420.dp)
                .focusRequester(licR).onFocusChanged { if (it.isFocused) lastFocusedRow = licR }
                .focusProperties {
                    left = sidebarR
                    up = projectR
                    down = restartR
                },
            onClick = { onClick(licR); onShowLicenses() })

        Spacer(Modifier.height(24.dp))

        SettingItem(
            title = context.getString(R.string.appstrings_settings_item_restart_app),
            value = "",
            icon = Icons.Default.RestartAlt,
            modifier = Modifier
                .width(420.dp)
                .focusRequester(restartR).onFocusChanged { if (it.isFocused) lastFocusedRow = restartR }
                .focusProperties {
                    left = sidebarR
                    up = licR
                    down = FocusRequester.Cancel
                },
            onClick = { onClick(restartR); onRestartApp() })
    }
}

@Composable
fun DebugSettingsContent(
    playerDrmEnabled: Boolean,
    onTogglePlayerDrm: (Boolean) -> Unit,
    drmR: FocusRequester,
    sidebarR: FocusRequester,
    onScrollToTop: () -> Unit = {},
    onClick: (FocusRequester) -> Unit
) {
    val context = LocalContext.current
    Column(verticalArrangement = Arrangement.spacedBy(24.dp)) {
        Text(
            context.getString(R.string.appstrings_settings_category_debug),
            style = MaterialTheme.typography.headlineMedium,
            color = KomorebiTheme.colors.textPrimary,
            fontWeight = FontWeight.Bold
        )
        SettingsSection(context.getString(R.string.setting_text_197f0ff2bea0)) {
            SettingItem(
                title = context.getString(R.string.setting_text_7d62c6bba7cd),
                value = if (playerDrmEnabled) "ON" else "OFF",
                icon = Icons.Default.Shield,
                modifier = Modifier
                    .focusRequester(drmR)
                    .onPreviewKeyEvent { event ->
                        if (event.key == Key.DirectionUp) {
                            if (event.type == KeyEventType.KeyDown) onScrollToTop()
                            true
                        } else {
                            false
                        }
                    }
                    .focusProperties {
                        left = sidebarR
                        up = FocusRequester.Cancel
                        down = FocusRequester.Cancel
                    },
                onClick = {
                    onClick(drmR)
                    onTogglePlayerDrm(!playerDrmEnabled)
                }
            )
            Text(
                context.getString(R.string.setting_text_e14b91467d6d),
                style = MaterialTheme.typography.bodySmall,
                color = KomorebiTheme.colors.textSecondary,
                modifier = Modifier.padding(start = 8.dp),
            )
        }
    }
}
