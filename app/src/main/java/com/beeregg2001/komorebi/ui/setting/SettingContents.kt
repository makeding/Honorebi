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
import com.beeregg2001.komorebi.common.AppStrings
import com.beeregg2001.komorebi.data.model.StreamQuality
import com.beeregg2001.komorebi.ui.home.UpgradeTourTargetId
import com.beeregg2001.komorebi.ui.home.upgradeSpotlightTarget
import com.beeregg2001.komorebi.ui.theme.KomorebiTheme
import com.beeregg2001.komorebi.viewmodel.PostRecordingBatch
import com.beeregg2001.komorebi.viewmodel.SmbServer
import java.time.LocalTime
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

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
    sidebarR: FocusRequester,
    onClick: (FocusRequester) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(24.dp)) {
        var extrasExpanded by remember { mutableStateOf(false) }
        val extrasToggleR = remember { FocusRequester() }
        val extrasEnabledCount = listOf(
            lateNightWatchMode,
            spoilerBlurEnabled,
            jikkyoFestivalAlert,
            cmPanicZapEnabled,
        ).count { it == "ON" }

        Text(
            AppStrings.SETTINGS_CATEGORY_GENERAL,
            style = MaterialTheme.typography.headlineMedium,
            color = KomorebiTheme.colors.textPrimary,
            fontWeight = FontWeight.Bold
        )

        SettingsSection("起動時の動作") {
            SettingItem(
                title = AppStrings.SETTINGS_ITEM_STARTUP_TAB,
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
                title = AppStrings.SETTINGS_ITEM_STARTUP_FOCUS_TARGET,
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
                title = AppStrings.SETTINGS_ITEM_STARTUP_CHANNEL,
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

        SettingsSection("視聴") {
            SettingItem(
                "N〇K除外モード",
                nhkExclusionLabel,
                Icons.Default.Block,
                modifier = Modifier.focusRequester(nhkExclusionR).focusProperties {
                    left = sidebarR
                    up = startupChannelR
                    down = extrasToggleR
                },
                focusedContainerColor = Color(0xFFFFE600),
                focusedContentColor = Color(0xFF0067A8),
                onClick = { onClick(nhkExclusionR); onEditNHKExclusion() },
            )
        }

        SettingsSection("おまけ") {
            SettingExpandRow(
                title = "おまけ・実験機能",
                summary = if (extrasEnabledCount == 0) "すべてOFF（4項目）" else "$extrasEnabledCount/4 有効",
                expanded = extrasExpanded,
                requester = extrasToggleR,
                sidebarR = sidebarR,
                upR = nhkExclusionR,
                downR = if (extrasExpanded) lateNightWatchR else FocusRequester.Cancel,
                onClick = onClick,
                onToggle = { extrasExpanded = !extrasExpanded },
            )
            if (extrasExpanded) {
                SettingItem(
                    "深夜アニメ監視モード",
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
                    "ネタバレ回避（タイトルぼかし）",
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
                    "実況勢いお祭り警報",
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
                    "CM緊急退避（ザッピングパニック）",
                    cmPanicZapEnabled,
                    Icons.Default.Bolt,
                    modifier = Modifier.focusRequester(cmPanicZapR).focusProperties {
                        left = sidebarR
                        up = jikkyoFestivalR
                        down = FocusRequester.Cancel
                    },
                    onClick = { onClick(cmPanicZapR); onToggleCmPanicZap() },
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
    val colors = KomorebiTheme.colors
    Column(verticalArrangement = Arrangement.spacedBy(24.dp)) {
        Text(
            "録画設定",
            style = MaterialTheme.typography.headlineMedium,
            color = colors.textPrimary,
            fontWeight = FontWeight.Bold
        )

        SettingsSection(AppStrings.SETTINGS_SECTION_RECORD_LIST) {
            SettingItem(
                AppStrings.SETTINGS_ITEM_DEFAULT_RECORD_VIEW,
                if (defaultRecordListView == "GRID") AppStrings.SETTINGS_VALUE_VIEW_GRID else AppStrings.SETTINGS_VALUE_VIEW_LIST,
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

        SettingsSection("録画後実行バッチの設定") {
            SettingItem(
                title = "新しいバッチを追加",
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
                    "登録されたバッチはありません",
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
                        value = "削除",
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
    Column(verticalArrangement = Arrangement.spacedBy(24.dp)) {
        val smbToggleR = remember { FocusRequester() }
        val experimentalToggleR = remember { FocusRequester() }
        var smbExpanded by remember { mutableStateOf(false) }
        var experimentalExpanded by remember { mutableStateOf(false) }

        Text(
            AppStrings.SETTINGS_CATEGORY_PLAYBACK,
            style = MaterialTheme.typography.headlineMedium,
            color = KomorebiTheme.colors.textPrimary,
            fontWeight = FontWeight.Bold
        )
        SettingsSection(AppStrings.SETTINGS_SECTION_QUALITY) {
            SettingItem(
                AppStrings.SETTINGS_ITEM_LIVE_QUALITY,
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
                AppStrings.SETTINGS_ITEM_VIDEO_QUALITY,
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
                title = "MPEG-TS オリジナル再生",
                value = if (preferOriginalMpegTs == "ON") "有効" else "無効",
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
        SettingsSection(AppStrings.SETTINGS_SECTION_SUBTITLE_AUDIO) {
            SettingItem(
                AppStrings.SETTINGS_ITEM_LIVE_SUBTITLE_DEFAULT,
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
                AppStrings.SETTINGS_ITEM_VIDEO_SUBTITLE_DEFAULT,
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
                AppStrings.SETTINGS_ITEM_SUBTITLE_FONT,
                if (subtitleFont == "arib") AppStrings.SETTINGS_VALUE_FONT_ARIB else AppStrings.SETTINGS_VALUE_FONT_DEFAULT,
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
                AppStrings.SETTINGS_ITEM_AUDIO_OUTPUT_MODE,
                if (audioMode == "DOWNMIX") AppStrings.SETTINGS_VALUE_AUDIO_DOWNMIX else AppStrings.SETTINGS_VALUE_AUDIO_PASSTHROUGH,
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

        SettingsSection("プレイヤー操作・UI設定") {
            SettingItem(
                title = "プレイヤーUIモード",
                value = if (uiMode == "CLASSIC") "クラシック (D-Pad完結)" else "モダン (オンスクリーン操作)",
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
                title = "CMスキップ",
                value = when (autoCmSkip) {
                    "MANUAL" -> "手動（決定ボタン）"
                    "AUTO" -> "自動"
                    else -> "オフ"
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
                title = "早送り・巻き戻し（1回）",
                value = "${seekStepSeconds}秒",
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

        SettingsSection("ファイルライブラリ (SMB) 再生設定") {
            SettingExpandRow(
                title = "SMB タイトル・字幕設定",
                summary = "4項目",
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
                    title = "動画タイトルの表示",
                    value = if (smbTitleMode == "RAW") "ファイル名そのまま" else "フレンドリー表示（標準）",
                    icon = Icons.Default.Subtitles,
                    modifier = Modifier.focusRequester(smbTitleModeR).focusProperties {
                        left = sidebarR
                        up = smbToggleR
                        down = smbSubtitleEnabledR
                    },
                    onClick = { onClick(smbTitleModeR); onSmbTitleMode() }
                )
                SettingItem(
                    title = "SMB 字幕の初期表示",
                    value = if (smbSubtitleEnabled == "ON") "表示" else "非表示（外部一致時は自動表示）",
                    icon = Icons.Default.Subtitles,
                    modifier = Modifier.focusRequester(smbSubtitleEnabledR).focusProperties {
                        left = sidebarR
                        up = smbTitleModeR
                        down = smbSubtitleStyleR
                    },
                    onClick = { onClick(smbSubtitleEnabledR); onSmbSubtitleEnabled() }
                )
                SettingItem(
                    title = "SMB 字幕の表示スタイル",
                    value = com.beeregg2001.komorebi.ui.video.smb.subtitle.SmbSubtitleStyle.fromKey(smbSubtitleStyle).label,
                    icon = Icons.Default.Subtitles,
                    modifier = Modifier.focusRequester(smbSubtitleStyleR).focusProperties {
                        left = sidebarR
                        up = smbSubtitleEnabledR
                        down = smbSubtitleSizeR
                    },
                    onClick = { onClick(smbSubtitleStyleR); onSmbSubtitleStyle() }
                )
                SettingItem(
                    title = "SMB 字幕の文字サイズ",
                    value = com.beeregg2001.komorebi.ui.video.smb.subtitle.SmbSubtitleSize.fromKey(smbSubtitleSize).label,
                    icon = Icons.Default.Subtitles,
                    modifier = Modifier.focusRequester(smbSubtitleSizeR).focusProperties {
                        left = sidebarR
                        up = smbSubtitleStyleR
                        down = experimentalToggleR
                    },
                    onClick = { onClick(smbSubtitleSizeR); onSmbSubtitleSize() }
                )
            }
        }

        SettingsSection("実験的な再生機能") {
            SettingExpandRow(
                title = "詳細・実験機能",
                summary = if (mirakurunDual == "ON") "1件有効" else "無効",
                expanded = experimentalExpanded,
                requester = experimentalToggleR,
                sidebarR = sidebarR,
                upR = if (smbExpanded) smbSubtitleSizeR else smbToggleR,
                downR = if (experimentalExpanded) mirakurunDualR else FocusRequester.Cancel,
                onClick = onClick,
                onToggle = { experimentalExpanded = !experimentalExpanded },
            )
            if (experimentalExpanded) {
                SettingItem(
                    title = "Mirakurun ソースの2画面同時再生・PiPを許可",
                    value = if (mirakurunDual == "ON") "有効" else "無効",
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
    Column(verticalArrangement = Arrangement.spacedBy(24.dp)) {
        Text(
            "番組表設定",
            style = MaterialTheme.typography.headlineMedium,
            color = KomorebiTheme.colors.textPrimary,
            fontWeight = FontWeight.Bold
        )
        SettingsSection("番組表表示設定") {
            SettingItem(
                "表示チャンネル数 (横軸)",
                "${pref.epgColumnCount} チャンネル",
                Icons.Default.ViewColumn,
                modifier = Modifier
                    .focusRequester(colR)
                    .focusProperties {
                        left = sidebarR; down = hourR; up = FocusRequester.Cancel
                    },
                onClick = { onClick(colR); onEditColumn() }
            )
            SettingItem(
                "表示時間数 (縦幅)",
                "${pref.epgVisibleHours} 時間",
                Icons.Default.Height,
                modifier = Modifier
                    .focusRequester(hourR)
                    .focusProperties {
                        left = sidebarR; up = colR; down = fontR
                    },
                onClick = { onClick(hourR); onEditHour() }
            )
            SettingItem(
                "文字サイズ",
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
    val homeSections = com.beeregg2001.komorebi.data.HomeSection.entries
    val resolvedSectionRs = if (sectionRs.size == homeSections.size) {
        sectionRs
    } else {
        remember { List(homeSections.size) { FocusRequester() } }
    }
    Column(verticalArrangement = Arrangement.spacedBy(24.dp)) {
        Text(
            AppStrings.SETTINGS_CATEGORY_HOME,
            style = MaterialTheme.typography.headlineMedium,
            color = KomorebiTheme.colors.textPrimary,
            fontWeight = FontWeight.Bold
        )
        SettingsSection(AppStrings.SETTINGS_SECTION_HOME_PICKUP) {
            SettingItem(
                AppStrings.SETTINGS_ITEM_PICKUP_GENRE,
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
                AppStrings.SETTINGS_ITEM_PICKUP_TIME,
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
                    AppStrings.SETTINGS_ITEM_EXCLUDE_PAID,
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
        SettingsSection("表示するセクション") {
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
    val environmentLabel = when (environment) {
        HomeEnvironment.ANDROID_TV -> "Android TV"
        HomeEnvironment.GOOGLE_TV -> "Google TV"
        HomeEnvironment.UNKNOWN -> "不明な端末"
    }

    Column(verticalArrangement = Arrangement.spacedBy(24.dp)) {
        Text(
            AppStrings.SETTINGS_CATEGORY_LAUNCHER,
            style = MaterialTheme.typography.headlineMedium,
            color = KomorebiTheme.colors.textPrimary,
            fontWeight = FontWeight.Bold
        )

        SettingsSection(AppStrings.SETTINGS_SECTION_LAUNCHER_TABS) {
            SettingItem(
                title = AppStrings.SETTINGS_ITEM_SHOW_APPS_TAB,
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

        SettingsSection(AppStrings.SETTINGS_SECTION_LAUNCHER_APPS) {
            SettingItem(
                title = AppStrings.SETTINGS_ITEM_LAUNCHER_APP_COLUMNS,
                value = if (appColumns == "AUTO") AppStrings.SETTINGS_VALUE_LAUNCHER_COLUMNS_AUTO else "${appColumns}列",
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
                title = AppStrings.SETTINGS_ITEM_LAUNCHER_APP_LABELS,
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

        SettingsSection(AppStrings.SETTINGS_SECTION_LAUNCHER_DEFAULT_HOME) {
            SettingItem(
                title = AppStrings.SETTINGS_ITEM_DEFAULT_HOME,
                value = "$environmentLabel / " + (if (isDefaultHome) AppStrings.SETTINGS_VALUE_DEFAULT_HOME_ON else AppStrings.SETTINGS_VALUE_DEFAULT_HOME_OFF),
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

        SettingsSection("操作フィードバック") {
            SettingItem(
                title = "UI マイクロ効果音",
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
                title = "フォーカス移動時のスクロール",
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
    showBangumiChineseInfoR: FocusRequester? = null,
    onToggleShowBangumiChineseInfo: () -> Unit = {},
    screensaverSleepMinutes: Int = 0,
    onCycleScreensaverSleep: () -> Unit = {},
    noSignalAllowSleep: Boolean = false,
    onToggleNoSignalAllowSleep: () -> Unit = {},
) {
    val isTimeLinked = themeSeason == "KOMOREBI" || themeSeason == "KYLE"
    val clockR = playerClockModeR ?: remember { FocusRequester() }
    val transitionR = liveProgramTransitionR ?: remember { FocusRequester() }
    val upcomingR = screensaverUpcomingR ?: remember { FocusRequester() }
    val galleryR = screensaverGalleryR ?: remember { FocusRequester() }
    val webUploadR = screensaverWebUploadR ?: remember { FocusRequester() }
    val playerPreviewR = screensaverPlayerPreviewR ?: remember { FocusRequester() }
    val bangumiChineseR = showBangumiChineseInfoR ?: remember { FocusRequester() }
    val screensaverSleepR = remember { FocusRequester() }
    val noSignalSleepR = remember { FocusRequester() }
    val baseThemeLabel =
        if (isTimeLinked) "時間連動テーマ" else if (!isDarkMode) AppStrings.SETTINGS_VALUE_THEME_DARK else AppStrings.SETTINGS_VALUE_THEME_LIGHT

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
        if (isTimeLinked) "時間連動セット" else AppStrings.SETTINGS_ITEM_THEME_COLOR
    val detailThemeLabel = if (isTimeLinked) {
        when (themeSeason) {
            "KOMOREBI" -> when (timeZoneName) {
                "MORNING" -> "朝焼け"
                "DAY" -> "木漏れ日"
                "EVENING" -> "夕焼け"
                else -> "月光"
            }

            "KYLE" -> when (timeZoneName) {
                "MORNING" -> "朝凪のカイル"
                "DAY" -> "海辺のカイル"
                "EVENING" -> "夕凪のカイル"
                else -> "深海の夜のカイル"
            }

            else -> themeSeason
        }
    } else {
        when (themeSeason) {
            "SPRING" -> AppStrings.SETTINGS_VALUE_SEASON_SPRING
            "SUMMER" -> AppStrings.SETTINGS_VALUE_SEASON_SUMMER
            "AUTUMN" -> AppStrings.SETTINGS_VALUE_SEASON_AUTUMN
            "WINTER" -> AppStrings.SETTINGS_VALUE_SEASON_WINTER
            "BLUE" -> AppStrings.SETTINGS_VALUE_SEASON_BLUE
            "KOMOREBI_DAY" -> "木漏れ日"
            "KOMOREBI_NIGHT" -> "月光"
            "KYLE_DAY" -> "海辺のカイル"
            "KYLE_NIGHT" -> "深海のカイル"
            else -> AppStrings.SETTINGS_VALUE_SEASON_DEFAULT
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(24.dp)) {
        Text(
            AppStrings.SETTINGS_CATEGORY_DISPLAY,
            style = MaterialTheme.typography.headlineMedium,
            color = KomorebiTheme.colors.textPrimary,
            fontWeight = FontWeight.Bold
        )
        SettingsSection(AppStrings.SETTINGS_SECTION_THEME) {
            SettingItem(
                AppStrings.SETTINGS_ITEM_BASE_THEME,
                baseThemeLabel,
                Icons.Default.Brightness4,
                modifier = Modifier
                    .focusRequester(modeR)
                    .focusProperties {
                        left = sidebarR
                        up = FocusRequester.Cancel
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
        SettingsSection(AppStrings.SETTINGS_SECTION_UI_CUSTOM) {
            SettingItem(
                "時刻の表示形式",
                when (preferences.timeFormat) {
                    "12H" -> "12時間表記 (AM/PM)"
                    "28H" -> "28時間表記 (24:00–27:59)"
                    else -> "24時間表記"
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
                "プレイヤーの時計", preferences.playerClockMode.label, Icons.Default.Schedule,
                modifier = Modifier.focusRequester(clockR).focusProperties {
                    left = sidebarR; up = timeFormatR; down = transitionR
                },
                onClick = { onClick(clockR); onEditPlayerClockMode() },
            )

            SettingItem(
                title = "番組切替時のタイトル表示",
                value = if (preferences.showLiveProgramTransitionTitle) "ON" else "OFF",
                icon = Icons.Default.LiveTv,
                modifier = Modifier.focusRequester(transitionR).focusProperties {
                    left = sidebarR; up = clockR; down = hideSubChannelsR
                },
                onClick = { onClick(transitionR); onToggleLiveProgramTransition() },
            )

            SettingItem(
                title = "サブチャンネルを非表示にする",
                value = if (preferences.hideSubChannels) "ON" else "OFF",
                icon = Icons.Default.FilterListOff,
                modifier = Modifier
                    .focusRequester(hideSubChannelsR)
                    .focusProperties {
                        left = sidebarR
                        up = transitionR
                        down = bangumiChineseR
                    },
                onClick = { onClick(hideSubChannelsR); onToggleHideSubChannels() }
            )

            SettingItem(
                title = "Bangumi の中国語タイトル・あらすじを表示",
                value = if (preferences.showBangumiChineseInfo) "ON" else "OFF",
                icon = Icons.Default.Translate,
                modifier = Modifier
                    .focusRequester(bangumiChineseR)
                    .focusProperties {
                        left = sidebarR
                        up = hideSubChannelsR
                        down = screensaverEnabledR
                    },
                onClick = { onClick(bangumiChineseR); onToggleShowBangumiChineseInfo() }
            )
        }
        var screensaverDetailsExpanded by remember { mutableStateOf(false) }
        val screensaverDetailsToggleR = remember { FocusRequester() }
        SettingsSection("スクリーンセーバー") {
            SettingItem(
                "アプリ内スクリーンセーバー",
                if (screensaverEnabled) "ON" else "OFF",
                Icons.Default.PhotoLibrary,
                modifier = Modifier.focusRequester(screensaverEnabledR).focusProperties {
                    left = sidebarR; up = bangumiChineseR; down = screensaverDetailsToggleR
                },
                onClick = { onClick(screensaverEnabledR); onToggleScreensaver() }
            )
            SettingExpandRow(
                title = "詳細設定（待ち時間・スリープ・画像管理）",
                summary = "画像 ${screensaverImageCount} 枚",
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
                "通常の待ち時間",
                "$screensaverTimeoutMinutes 分",
                Icons.Default.Timer,
                modifier = Modifier.focusRequester(screensaverTimeoutR).focusProperties {
                    left = sidebarR; up = screensaverDetailsToggleR; down = screensaverPlayerTimeoutR
                },
                onClick = { onClick(screensaverTimeoutR); onCycleScreensaverTimeout() }
            )
            SettingItem(
                "一時停止中の待ち時間",
                "$screensaverPlayerTimeoutMinutes 分",
                Icons.Default.PauseCircle,
                modifier = Modifier.focusRequester(screensaverPlayerTimeoutR).focusProperties {
                    left = sidebarR; up = screensaverTimeoutR; down = screensaverPlayerStyleR
                },
                onClick = { onClick(screensaverPlayerTimeoutR); onCycleScreensaverPlayerTimeout() }
            )
            SettingItem(
                "一時停止中のスタイル",
                if (screensaverPlayerStyle == "PLAYER") "プレーヤーと時計" else "スクリーンセーバー",
                Icons.Default.PictureInPicture,
                modifier = Modifier.focusRequester(screensaverPlayerStyleR).focusProperties {
                    left = sidebarR; up = screensaverPlayerTimeoutR; down = playerEndSleepR
                },
                onClick = { onClick(screensaverPlayerStyleR); onCycleScreensaverPlayerStyle() }
            )
            SettingItem(
                "再生終了後の画面保持",
                if (playerEndSleepMinutes == 0) "保持しない" else "$playerEndSleepMinutes 分",
                Icons.Default.Bedtime,
                modifier = Modifier.focusRequester(playerEndSleepR).focusProperties {
                    left = sidebarR; up = screensaverPlayerStyleR; down = screensaverSleepR
                },
                onClick = { onClick(playerEndSleepR); onCyclePlayerEndSleep() }
            )
            Text(
                "再生終了後、保持時間を過ぎるとテレビのスリープ設定に従います。",
                style = MaterialTheme.typography.bodySmall,
                color = KomorebiTheme.colors.textSecondary,
            )
            SettingItem(
                "スクリーンセーバー後のスリープ",
                if (screensaverSleepMinutes == 0) "しない" else "$screensaverSleepMinutes 分",
                Icons.Default.Bedtime,
                modifier = Modifier.focusRequester(screensaverSleepR).focusProperties {
                    left = sidebarR; up = playerEndSleepR; down = noSignalSleepR
                },
                onClick = { onClick(screensaverSleepR); onCycleScreensaverSleep() }
            )
            SettingItem(
                "無信号時にスリープを許可",
                if (noSignalAllowSleep) "ON" else "OFF",
                Icons.Default.Bedtime,
                modifier = Modifier.focusRequester(noSignalSleepR).focusProperties {
                    left = sidebarR; up = screensaverSleepR; down = screensaverIntervalR
                },
                onClick = { onClick(noSignalSleepR); onToggleNoSignalAllowSleep() }
            )
            Text(
                "アプリ内スクリーンセーバーが無効なとき、TV入力の無信号画面で画面保持を解除してテレビのスリープを許可します。",
                style = MaterialTheme.typography.bodySmall,
                color = KomorebiTheme.colors.textSecondary,
            )
            SettingItem(
                "画像の切り替え間隔",
                "$screensaverIntervalSeconds 秒",
                Icons.Default.Slideshow,
                modifier = Modifier.focusRequester(screensaverIntervalR).focusProperties {
                    left = sidebarR; up = noSignalSleepR; down = screensaverTransitionR
                },
                onClick = { onClick(screensaverIntervalR); onCycleScreensaverInterval() }
            )
            SettingItem(
                "切り替え効果",
                when (screensaverTransition) { "FADE" -> "フェード"; "SLIDE" -> "スライド"; else -> "なし" },
                Icons.Default.Transform,
                modifier = Modifier.focusRequester(screensaverTransitionR).focusProperties {
                    left = sidebarR; up = screensaverIntervalR; down = screensaverImagesR
                },
                onClick = { onClick(screensaverTransitionR); onCycleScreensaverTransition() }
            )
            SettingItem(
                "画像を追加",
                if (screensaverImageCount == 0) "未選択" else "${screensaverImageCount} 枚",
                Icons.Default.AddPhotoAlternate,
                modifier = Modifier.focusRequester(screensaverImagesR).focusProperties {
                    left = sidebarR; up = screensaverTransitionR; down = webUploadR
                },
                onClick = { onClick(screensaverImagesR); onPickScreensaverImages() }
            )
            SettingItem(
                "スマホから画像を管理",
                if (screensaverImageCount == 0) "QRコードで追加" else "QRコード・現在 ${screensaverImageCount} 枚",
                Icons.Default.QrCode,
                modifier = Modifier.focusRequester(webUploadR).focusProperties {
                    left = sidebarR; up = screensaverImagesR; down = galleryR
                },
                onClick = { onClick(webUploadR); onOpenScreensaverWebUpload() }
            )
            SettingItem(
                "登録画像一覧",
                "${screensaverImageCount} 枚",
                Icons.Default.PhotoLibrary,
                modifier = Modifier.focusRequester(galleryR).focusProperties {
                    left = sidebarR; up = webUploadR; down = upcomingR
                },
                onClick = { onClick(galleryR); onShowScreensaverGallery() }
            )
            SettingItem(
                "これからの録画予定を表示",
                if (screensaverShowUpcoming) "ON" else "OFF",
                Icons.Default.Event,
                modifier = Modifier.focusRequester(upcomingR).focusProperties {
                    left = sidebarR; up = galleryR; down = screensaverPreviewR
                },
                onClick = { onClick(upcomingR); onToggleScreensaverUpcoming() }
            )
            SettingItem(
                "プレビュー",
                "5 秒ごとに切り替え",
                Icons.Default.Preview,
                modifier = Modifier.focusRequester(screensaverPreviewR).focusProperties {
                    left = sidebarR; up = upcomingR; down = playerPreviewR
                },
                onClick = { onClick(screensaverPreviewR); onPreviewScreensaver() }
            )
            SettingItem(
                "一時停止中のプレビュー",
                if (screensaverPlayerStyle == "PLAYER") "プレーヤーと時計" else "スクリーンセーバー",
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
    commentWordCounter: String,
    onLayer: () -> Unit,
    onEngine: () -> Unit,
    onToggleWordCounter: () -> Unit,
    onEdit: (String, String) -> Unit,
    onT: () -> Unit,
    defR: FocusRequester,
    spR: FocusRequester,
    szR: FocusRequester,
    opR: FocusRequester,
    mxR: FocusRequester,
    layerR: FocusRequester,
    engineR: FocusRequester,
    wordCounterR: FocusRequester,
    sidebarR: FocusRequester,
    onClick: (FocusRequester) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(24.dp)) {
        Text(
            AppStrings.SETTINGS_CATEGORY_COMMENT,
            style = MaterialTheme.typography.headlineMedium,
            color = KomorebiTheme.colors.textPrimary,
            fontWeight = FontWeight.Bold
        )
        SettingsSection(AppStrings.SETTINGS_SECTION_COMMENT_DISPLAY) {
            SettingItem(
                AppStrings.SETTINGS_ITEM_DEFAULT_DISPLAY,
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
                AppStrings.SETTINGS_ITEM_COMMENT_SPEED,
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
                    AppStrings.SETTINGS_INPUT_COMMENT_SPEED,
                    speed
                )
                })
            SettingItem(
                AppStrings.SETTINGS_ITEM_COMMENT_SIZE,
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
                    AppStrings.SETTINGS_INPUT_COMMENT_SIZE,
                    size
                )
                })
            SettingItem(
                AppStrings.SETTINGS_ITEM_COMMENT_OPACITY,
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
                    AppStrings.SETTINGS_INPUT_COMMENT_OPACITY,
                    opacity
                )
                })
            SettingItem(
                AppStrings.SETTINGS_ITEM_COMMENT_MAX_LINES,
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
                    AppStrings.SETTINGS_INPUT_COMMENT_MAX_LINES,
                    max
                )
                })
        }
        SettingsSection(AppStrings.SETTINGS_SECTION_COMMENT_LAYER) {
            SettingItem(
                AppStrings.SETTINGS_ITEM_SUBTITLE_COMMENT_LAYER,
                if (layerOrder == "CommentOnTop") AppStrings.DIALOG_LAYER_COMMENT_TOP else AppStrings.DIALOG_LAYER_SUBTITLE_TOP,
                Icons.Default.Layers,
                modifier = Modifier.focusRequester(layerR).focusProperties {
                    left = sidebarR
                    up = mxR
                    down = engineR
                },
                onClick = { onClick(layerR); onLayer() },
            )
            SettingItem(
                AppStrings.SETTINGS_ITEM_COMMENT_ENGINE,
                when {
                    commentEngine.equals("DFM", ignoreCase = true) -> AppStrings.DIALOG_COMMENT_ENGINE_DFM
                    commentEngine.equals("GLES", ignoreCase = true) -> AppStrings.DIALOG_COMMENT_ENGINE_GLES
                    else -> AppStrings.DIALOG_COMMENT_ENGINE_DFM_HARDWARE
                },
                Icons.Default.Memory,
                modifier = Modifier
                    .upgradeSpotlightTarget(UpgradeTourTargetId.COMMENT_ENGINE_SETTING)
                    .focusRequester(engineR).focusProperties {
                    left = sidebarR
                    up = layerR
                    down = wordCounterR
                },
                onClick = { onClick(engineR); onEngine() },
            )
            SettingItem(
                "実況ワードカウンター（草・ｷﾀ━）",
                commentWordCounter,
                Icons.Default.BarChart,
                modifier = Modifier.focusRequester(wordCounterR).focusProperties {
                    left = sidebarR
                    up = engineR
                    down = FocusRequester.Cancel
                },
                onClick = { onClick(wordCounterR); onToggleWordCounter() },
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
    onClearChannelHistory: () -> Unit,
    onClearWatchHistory: () -> Unit,
    allR: FocusRequester,
    logoR: FocusRequester,
    thumbR: FocusRequester,
    epgR: FocusRequester,
    recordingR: FocusRequester,
    channelHistoryR: FocusRequester,
    watchHistoryR: FocusRequester,
    sidebarR: FocusRequester,
    onClick: (FocusRequester) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(24.dp)) {
        var individualExpanded by remember { mutableStateOf(false) }
        val individualToggleR = remember { FocusRequester() }

        Text(
            AppStrings.SETTINGS_CATEGORY_CACHE,
            style = MaterialTheme.typography.headlineMedium,
            color = KomorebiTheme.colors.textPrimary,
            fontWeight = FontWeight.Bold
        )

        SettingsSection("一括操作") {
            SettingItem(
                title = "すべてのキャッシュを削除",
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

        SettingsSection("個別に削除") {
            SettingExpandRow(
                title = "種類別にキャッシュを削除",
                summary = "4項目",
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
                    title = "局ロゴキャッシュを削除",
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
                    title = "サムネイルキャッシュを削除",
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
                    title = "番組表キャッシュを削除",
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
                    title = "録画リストキャッシュを削除",
                    value = "",
                    icon = Icons.Default.VideoLibrary,
                    modifier = Modifier
                        .focusRequester(recordingR)
                        .focusProperties {
                            left = sidebarR
                            up = epgR
                            down = channelHistoryR
                        },
                    onClick = { onClick(recordingR); onClearRecording() }
                )
            }
        }

        SettingsSection(AppStrings.SETTINGS_SECTION_HISTORY) {
            SettingItem(
                AppStrings.SETTINGS_ITEM_CLEAR_CHANNEL_HISTORY,
                "",
                Icons.Default.History,
                modifier = Modifier
                    .focusRequester(channelHistoryR)
                    .focusProperties {
                        left = sidebarR
                        up = if (individualExpanded) recordingR else individualToggleR
                        down = watchHistoryR
                    },
                onClick = { onClick(channelHistoryR); onClearChannelHistory() })
            SettingItem(
                AppStrings.SETTINGS_ITEM_CLEAR_WATCH_HISTORY,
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
                Image(
                    painter = painterResource(R.drawable.honorebi_mark),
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
                            Toast.makeText(context, "デバッグメニューが有効化されました", Toast.LENGTH_SHORT).show()
                        }
                    } else {
                        Toast.makeText(context, "デバッグメニューは既に有効です", Toast.LENGTH_SHORT).show()
                    }
                }
            }
        )

        Spacer(Modifier.height(12.dp))
        SettingItem(
            title = "What's New",
            value = "このバージョンの新機能",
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
            title = "ベータ版を受け取る",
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
            is com.beeregg2001.komorebi.util.UpdateState.Checking -> "確認中…"
            is com.beeregg2001.komorebi.util.UpdateState.UpToDate -> "最新です"
            is com.beeregg2001.komorebi.util.UpdateState.UpdateAvailable -> "更新があります"
            is com.beeregg2001.komorebi.util.UpdateState.Installing -> "インストール中…"
            is com.beeregg2001.komorebi.util.UpdateState.AwaitingInstallConfirmation -> "インストール確認待ち"
            is com.beeregg2001.komorebi.util.UpdateState.Cancelled -> "キャンセルしました"
            else -> "未確認"
        }
        SettingItem(
            title = "更新を確認",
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
            title = "テレビ再生能力",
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
            AppStrings.SETTINGS_ITEM_PROJECT_GITHUB,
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
            AppStrings.SETTINGS_ITEM_OSS_LICENSES,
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
            title = AppStrings.SETTINGS_ITEM_RESTART_APP,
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
    Column(verticalArrangement = Arrangement.spacedBy(24.dp)) {
        Text(
            AppStrings.SETTINGS_CATEGORY_DEBUG,
            style = MaterialTheme.typography.headlineMedium,
            color = KomorebiTheme.colors.textPrimary,
            fontWeight = FontWeight.Bold
        )
        SettingsSection("プレイヤー") {
            SettingItem(
                title = "プレイヤー DRM (画面キャプチャ防止)",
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
                "再生画面をセキュアサーフェスとして保護します。scrcpy等のリモート操作時に映像転送を抑止し、動作を軽量化します（デフォルト: ON）。",
                style = MaterialTheme.typography.bodySmall,
                color = KomorebiTheme.colors.textSecondary,
                modifier = Modifier.padding(start = 8.dp),
            )
        }
    }
}
