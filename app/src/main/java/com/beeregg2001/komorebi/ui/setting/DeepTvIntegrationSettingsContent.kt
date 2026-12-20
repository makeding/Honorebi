@file:OptIn(ExperimentalComposeUiApi::class)

package com.beeregg2001.komorebi.ui.setting

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Dialpad
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.PictureInPictureAlt
import androidx.compose.material.icons.filled.QueuePlayNext
import androidx.compose.material.icons.filled.SettingsInputHdmi
import androidx.compose.material.icons.filled.SettingsRemote
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.beeregg2001.komorebi.common.AppStrings
import com.beeregg2001.komorebi.common.safeRequestFocus
import com.beeregg2001.komorebi.data.BackgroundPlaybackMode
import com.beeregg2001.komorebi.data.DeepTvFeature
import com.beeregg2001.komorebi.data.DeepTvFeatureSettings
import com.beeregg2001.komorebi.data.TifNoSignalStyle
import com.beeregg2001.komorebi.ui.theme.KomorebiTheme

object DeepTvItemIndex {
    const val WATCH_NEXT = 0
    const val NEXT_EPISODE = 1
    const val PREVIEW_LIVE = 2
    const val PREVIEW_RECORDINGS = 3
    const val REMOTE_KEYS = 4
    const val NUMBER_TUNING = 5
    const val OS_PIP = 6
    const val TIF_TOGGLE = 7
    const val TIF_HIDE_EMPTY = 8
    const val TIF_NO_SIGNAL = 9
    const val CAST_ACCESS = 10
    const val TIF_SHOW_TUNERS = 11
    const val COUNT = 12
}

private enum class DeepTvSubPage(val title: String) {
    ROOT(AppStrings.SETTINGS_CATEGORY_DEEP_TV),
    HOME_CHANNELS("ホーム画面連携"),
    REMOTE("TVリモコン操作"),
    TIF("TV入力（TIF）統合"),
}

@Composable
fun DeepTvIntegrationSettingsContent(
    supported: Boolean,
    enabled: Boolean,
    lockedByMainSystem: Boolean,
    hideEmptyInputs: Boolean,
    showTunerInputs: Boolean,
    noSignalStyle: TifNoSignalStyle,
    features: DeepTvFeatureSettings = DeepTvFeatureSettings(),
    pipSupported: Boolean = true,
    itemRs: List<FocusRequester>,
    sidebarR: FocusRequester,
    onToggleFeature: (DeepTvFeature) -> Unit = {},
    onCycleBackgroundPlaybackMode: () -> Unit = {},
    onToggleEnabled: () -> Unit,
    onToggleHideEmpty: () -> Unit,
    onToggleShowTuners: () -> Unit,
    onEditNoSignalStyle: () -> Unit,
    onRefreshTif: () -> Unit,
    onClick: (FocusRequester) -> Unit,
    scrollState: ScrollState? = null,
    isDialogOpen: Boolean = false,
) {
    val colors = KomorebiTheme.colors
    val expanded = supported && (enabled || lockedByMainSystem)

    var subPage by remember { mutableStateOf(DeepTvSubPage.ROOT) }
    var navigating by remember { mutableStateOf(false) }
    var originRequesterIndex by remember { mutableIntStateOf(DeepTvItemIndex.OS_PIP) }

    val backRowR = remember { FocusRequester() }
    val hubHomeChannelsR = remember { FocusRequester() }
    val hubRemoteR = remember { FocusRequester() }
    val hubTifR = remember { FocusRequester() }
    val tifFirst = remember { FocusRequester() }
    val tifLast = remember { FocusRequester() }

    fun openSubPage(target: DeepTvSubPage, originIndex: Int) {
        originRequesterIndex = originIndex
        subPage = target
        navigating = true
    }

    fun returnToRoot() {
        subPage = DeepTvSubPage.ROOT
        navigating = true
    }

    LaunchedEffect(subPage) {
        if (!navigating) return@LaunchedEffect
        scrollState?.scrollTo(0)
        withFrameNanos { }
        val target = when (subPage) {
            DeepTvSubPage.ROOT -> when (originRequesterIndex) {
                DeepTvItemIndex.WATCH_NEXT -> hubHomeChannelsR
                DeepTvItemIndex.REMOTE_KEYS -> hubRemoteR
                DeepTvItemIndex.TIF_TOGGLE -> hubTifR
                else -> itemRs[DeepTvItemIndex.OS_PIP]
            }
            DeepTvSubPage.HOME_CHANNELS -> itemRs[DeepTvItemIndex.WATCH_NEXT]
            DeepTvSubPage.REMOTE -> itemRs[DeepTvItemIndex.REMOTE_KEYS]
            DeepTvSubPage.TIF -> if (!lockedByMainSystem) itemRs[DeepTvItemIndex.TIF_TOGGLE] else backRowR
        }
        target.safeRequestFocus("DeepTv_Navigate")
        navigating = false
    }

    val tifStatusValue = when {
        lockedByMainSystem -> "ON（メインシステム）"
        !supported -> "非対応"
        enabled -> "ON"
        else -> "OFF"
    }
    val tifStatusNote = when {
        lockedByMainSystem -> "メインシステムがTV入力のため無効にできません。接続設定でメインシステムを変更してください。"
        !supported -> "この端末では Android TV Input Framework 対応の外部入力・チューナーが検出されなかったため利用できません。"
        enabled -> "ホーム右上の「TV入力」やメインシステム選択から、HDMI外部入力・TVチャンネルをアプリ内で開きます。"
        else -> "アプリ内のTV入力統合はオフです。ホーム右上の「TV入力」はテレビ標準の入力切替アプリを起動します。"
    }
    val effectiveBgMode = if (!pipSupported && features.backgroundPlaybackMode == BackgroundPlaybackMode.PIP) {
        BackgroundPlaybackMode.OFF
    } else {
        features.backgroundPlaybackMode
    }
    val homeEnabledCount = listOf(
        features.watchNextEnabled,
        features.nextEpisodeActive,
        features.previewLiveEnabled,
        features.previewRecordingsEnabled,
    ).count { it }
    val remoteEnabledCount = listOf(
        features.remoteShortcutKeysEnabled,
        features.remoteNumberTuningEnabled,
    ).count { it }

    Column(
        modifier = Modifier.handleSettingBackKey(enabled = subPage != DeepTvSubPage.ROOT && !isDialogOpen) {
            returnToRoot()
        },
        verticalArrangement = Arrangement.spacedBy(24.dp),
    ) {
        Text(
            text = subPage.title,
            style = MaterialTheme.typography.headlineMedium,
            color = colors.textPrimary,
            fontWeight = FontWeight.Bold,
        )

        when (subPage) {
            DeepTvSubPage.ROOT -> {
                SettingsSection("バックグラウンド再生・PiP") {
                    SettingItem(
                        title = "バックグラウンド再生動作",
                        value = effectiveBgMode.label,
                        icon = Icons.Default.PictureInPictureAlt,
                        modifier = Modifier.settingItemFocus(
                            requester = itemRs[DeepTvItemIndex.OS_PIP],
                            sidebarR = sidebarR,
                            upR = FocusRequester.Cancel,
                            downR = hubHomeChannelsR,
                        ),
                        onClick = {
                            onClick(itemRs[DeepTvItemIndex.OS_PIP])
                            onCycleBackgroundPlaybackMode()
                        },
                    )
                    SettingSectionNote(
                        when (effectiveBgMode) {
                            BackgroundPlaybackMode.PIP ->
                                "再生中にホーム移動するとOS標準の小窓（PiP）で再生を継続します。"
                            BackgroundPlaybackMode.AUDIO_ONLY ->
                                "他のアプリ操作中やホーム画面でも音声のみ再生を継続します（TIF外部入力は非対応）。"
                            BackgroundPlaybackMode.OFF ->
                                "ホーム移動や本体スタンバイ時に再生を停止します。"
                        }
                    )
                }

                SettingsSection("Android TV 連携") {
                    SettingItem(
                        title = "ホーム画面連携",
                        value = if (homeEnabledCount == 0) "OFF" else "Watch Next・チャンネル（$homeEnabledCount/4）",
                        icon = Icons.Default.Home,
                        modifier = Modifier.settingItemFocus(
                            requester = hubHomeChannelsR,
                            sidebarR = sidebarR,
                            upR = itemRs[DeepTvItemIndex.OS_PIP],
                            downR = hubRemoteR,
                        ),
                        onClick = {
                            onClick(hubHomeChannelsR)
                            openSubPage(DeepTvSubPage.HOME_CHANNELS, DeepTvItemIndex.WATCH_NEXT)
                        },
                    )
                    SettingItem(
                        title = "TVリモコン操作",
                        value = if (remoteEnabledCount == 0) "OFF" else "$remoteEnabledCount/2 有効",
                        icon = Icons.Default.SettingsRemote,
                        modifier = Modifier.settingItemFocus(
                            requester = hubRemoteR,
                            sidebarR = sidebarR,
                            upR = hubHomeChannelsR,
                            downR = hubTifR,
                        ),
                        onClick = {
                            onClick(hubRemoteR)
                            openSubPage(DeepTvSubPage.REMOTE, DeepTvItemIndex.REMOTE_KEYS)
                        },
                    )
                    SettingItem(
                        title = "TV入力（TIF）統合",
                        value = tifStatusValue,
                        icon = Icons.Default.SettingsInputHdmi,
                        modifier = Modifier.settingItemFocus(
                            requester = hubTifR,
                            sidebarR = sidebarR,
                            upR = hubRemoteR,
                            downR = itemRs[DeepTvItemIndex.CAST_ACCESS],
                        ),
                        onClick = {
                            onClick(hubTifR)
                            openSubPage(DeepTvSubPage.TIF, DeepTvItemIndex.TIF_TOGGLE)
                        },
                    )
                }

                SettingsSection("アクセス許可") {
                    CastAccessSettings(
                        modifier = Modifier.settingItemFocus(
                            requester = itemRs[DeepTvItemIndex.CAST_ACCESS],
                            sidebarR = sidebarR,
                            upR = hubTifR,
                            downR = FocusRequester.Cancel,
                        ),
                    )
                }
            }

            DeepTvSubPage.HOME_CHANNELS -> {
                SettingSubPageBackRow(
                    title = "TV統合に戻る",
                    requester = backRowR,
                    sidebarR = sidebarR,
                    downR = itemRs[DeepTvItemIndex.WATCH_NEXT],
                    onClick = onClick,
                    onBack = ::returnToRoot,
                )

                SettingsSection("Watch Next（次に観る）連携") {
                    val nextEpisodeDown = itemRs[DeepTvItemIndex.PREVIEW_LIVE]
                    SettingItem(
                        title = "Watch Next に番組を表示",
                        value = if (features.watchNextEnabled) "ON" else "OFF",
                        icon = Icons.Default.QueuePlayNext,
                        modifier = Modifier.settingItemFocus(
                            requester = itemRs[DeepTvItemIndex.WATCH_NEXT],
                            sidebarR = sidebarR,
                            upR = backRowR,
                            downR = if (features.watchNextEnabled) itemRs[DeepTvItemIndex.NEXT_EPISODE] else nextEpisodeDown,
                        ),
                        onClick = {
                            onClick(itemRs[DeepTvItemIndex.WATCH_NEXT])
                            onToggleFeature(DeepTvFeature.WATCH_NEXT)
                        },
                    )
                    SettingItem(
                        title = "シリーズ視聴完了時に次のエピソードを提案",
                        value = if (features.watchNextNextEpisodeEnabled) "ON" else "OFF",
                        icon = Icons.Default.SkipNext,
                        enabled = features.watchNextEnabled,
                        modifier = Modifier.settingItemFocus(
                            requester = itemRs[DeepTvItemIndex.NEXT_EPISODE],
                            sidebarR = sidebarR,
                            upR = itemRs[DeepTvItemIndex.WATCH_NEXT],
                            downR = nextEpisodeDown,
                        ),
                        onClick = {
                            onClick(itemRs[DeepTvItemIndex.NEXT_EPISODE])
                            onToggleFeature(DeepTvFeature.WATCH_NEXT_NEXT_EPISODE)
                        },
                    )
                    SettingSectionNote("Android TV / Google TV ホームの「次に観る」に、視聴中の録画・新着録画・シリーズの次回エピソードを自動登録します。")
                }

                SettingsSection("ホーム画面チャンネル公開") {
                    SettingItem(
                        title = "「放送中の番組（ライブ）」チャンネルを公開",
                        value = if (features.previewLiveEnabled) "ON" else "OFF",
                        icon = Icons.Default.LiveTv,
                        modifier = Modifier.settingItemFocus(
                            requester = itemRs[DeepTvItemIndex.PREVIEW_LIVE],
                            sidebarR = sidebarR,
                            upR = if (features.watchNextEnabled) itemRs[DeepTvItemIndex.NEXT_EPISODE] else itemRs[DeepTvItemIndex.WATCH_NEXT],
                            downR = itemRs[DeepTvItemIndex.PREVIEW_RECORDINGS],
                        ),
                        onClick = {
                            onClick(itemRs[DeepTvItemIndex.PREVIEW_LIVE])
                            onToggleFeature(DeepTvFeature.PREVIEW_LIVE)
                        },
                    )
                    SettingItem(
                        title = "「新着録画」チャンネルを公開",
                        value = if (features.previewRecordingsEnabled) "ON" else "OFF",
                        icon = Icons.Default.VideoLibrary,
                        modifier = Modifier.settingItemFocus(
                            requester = itemRs[DeepTvItemIndex.PREVIEW_RECORDINGS],
                            sidebarR = sidebarR,
                            upR = itemRs[DeepTvItemIndex.PREVIEW_LIVE],
                            downR = FocusRequester.Cancel,
                        ),
                        onClick = {
                            onClick(itemRs[DeepTvItemIndex.PREVIEW_RECORDINGS])
                            onToggleFeature(DeepTvFeature.PREVIEW_RECORDINGS)
                        },
                    )
                    SettingSectionNote("Android TV ホーム画面に専用チャンネル行を追加します。オフにするとホーム画面から該当チャンネルを削除します。")
                }
            }

            DeepTvSubPage.REMOTE -> {
                SettingSubPageBackRow(
                    title = "TV統合に戻る",
                    requester = backRowR,
                    sidebarR = sidebarR,
                    downR = itemRs[DeepTvItemIndex.REMOTE_KEYS],
                    onClick = onClick,
                    onBack = ::returnToRoot,
                )

                SettingsSection("TVリモコン操作") {
                    SettingItem(
                        title = "専用キーショートカット（番組表・録画・テレビ）",
                        value = if (features.remoteShortcutKeysEnabled) "ON" else "OFF",
                        icon = Icons.Default.SettingsRemote,
                        modifier = Modifier.settingItemFocus(
                            requester = itemRs[DeepTvItemIndex.REMOTE_KEYS],
                            sidebarR = sidebarR,
                            upR = backRowR,
                            downR = itemRs[DeepTvItemIndex.NUMBER_TUNING],
                        ),
                        onClick = {
                            onClick(itemRs[DeepTvItemIndex.REMOTE_KEYS])
                            onToggleFeature(DeepTvFeature.REMOTE_SHORTCUT_KEYS)
                        },
                    )
                    SettingItem(
                        title = "数字キー（0〜9）で直接選局",
                        value = if (features.remoteNumberTuningEnabled) "ON" else "OFF",
                        icon = Icons.Default.Dialpad,
                        modifier = Modifier.settingItemFocus(
                            requester = itemRs[DeepTvItemIndex.NUMBER_TUNING],
                            sidebarR = sidebarR,
                            upR = itemRs[DeepTvItemIndex.REMOTE_KEYS],
                            downR = FocusRequester.Cancel,
                        ),
                        onClick = {
                            onClick(itemRs[DeepTvItemIndex.NUMBER_TUNING])
                            onToggleFeature(DeepTvFeature.REMOTE_NUMBER_TUNING)
                        },
                    )
                    SettingSectionNote("リモコンの「番組表」「録画」「テレビ」ボタンでの直接移動や、数字ボタン（リモコン番号 1〜12 / 3桁チャンネル番号）でのダイレクト選局を有効にします。")
                }
            }

            DeepTvSubPage.TIF -> {
                val toggleDown = if (expanded) itemRs[DeepTvItemIndex.TIF_SHOW_TUNERS] else FocusRequester.Cancel
                SettingSubPageBackRow(
                    title = "TV統合に戻る",
                    requester = backRowR,
                    sidebarR = sidebarR,
                    downR = if (!lockedByMainSystem) itemRs[DeepTvItemIndex.TIF_TOGGLE] else toggleDown,
                    onClick = onClick,
                    onBack = ::returnToRoot,
                )

                SettingsSection("外部入力・内蔵チューナー（TIF）") {
                    SettingItem(
                        title = "TV入力（TIF）統合を有効にする",
                        value = tifStatusValue,
                        icon = Icons.Default.SettingsInputHdmi,
                        enabled = !lockedByMainSystem,
                        modifier = Modifier.settingItemFocus(
                            requester = itemRs[DeepTvItemIndex.TIF_TOGGLE],
                            sidebarR = sidebarR,
                            upR = backRowR,
                            downR = toggleDown,
                        ),
                        onClick = {
                            onClick(itemRs[DeepTvItemIndex.TIF_TOGGLE])
                            onToggleEnabled()
                        },
                    )
                    SettingSectionNote(tifStatusNote)
                }

                if (expanded) {
                    SettingsSection("表示・動作設定") {
                        SettingItem(
                            title = "入力ソースにテレビ信号を表示",
                            value = if (showTunerInputs) "ON" else "OFF",
                            icon = Icons.Default.FilterList,
                            modifier = Modifier.settingItemFocus(
                                requester = itemRs[DeepTvItemIndex.TIF_SHOW_TUNERS],
                                sidebarR = sidebarR,
                                upR = if (!lockedByMainSystem) itemRs[DeepTvItemIndex.TIF_TOGGLE] else backRowR,
                                downR = itemRs[DeepTvItemIndex.TIF_HIDE_EMPTY],
                            ),
                            onClick = {
                                onClick(itemRs[DeepTvItemIndex.TIF_SHOW_TUNERS])
                                onToggleShowTuners()
                            },
                        )
                        SettingItem(
                            title = "チャンネル未登録のTV入力を非表示",
                            value = if (hideEmptyInputs) "ON" else "OFF",
                            icon = Icons.Default.FilterList,
                            modifier = Modifier.settingItemFocus(
                                requester = itemRs[DeepTvItemIndex.TIF_HIDE_EMPTY],
                                sidebarR = sidebarR,
                                upR = itemRs[DeepTvItemIndex.TIF_SHOW_TUNERS],
                                downR = itemRs[DeepTvItemIndex.TIF_NO_SIGNAL],
                            ),
                            onClick = {
                                onClick(itemRs[DeepTvItemIndex.TIF_HIDE_EMPTY])
                                onToggleHideEmpty()
                            },
                        )
                        SettingItem(
                            title = "TV入力の信号なし表示",
                            value = noSignalStyle.label,
                            icon = Icons.Default.Tv,
                            modifier = Modifier.settingItemFocus(
                                requester = itemRs[DeepTvItemIndex.TIF_NO_SIGNAL],
                                sidebarR = sidebarR,
                                upR = itemRs[DeepTvItemIndex.TIF_HIDE_EMPTY],
                                downR = tifFirst,
                            ),
                            onClick = {
                                onClick(itemRs[DeepTvItemIndex.TIF_NO_SIGNAL])
                                onEditNoSignalStyle()
                            },
                        )
                    }

                    SettingsSection("TV入力ソース管理") {
                        TifInputSettings(
                            onRefresh = onRefreshTif,
                            first = tifFirst,
                            last = tifLast,
                            before = itemRs[DeepTvItemIndex.TIF_NO_SIGNAL],
                            after = FocusRequester.Cancel,
                            sidebar = sidebarR,
                        )
                    }
                }
            }
        }
    }
}
