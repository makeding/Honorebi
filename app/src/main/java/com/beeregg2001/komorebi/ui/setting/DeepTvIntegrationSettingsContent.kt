@file:OptIn(ExperimentalComposeUiApi::class)

package com.beeregg2001.komorebi.ui.setting

import com.beeregg2001.komorebi.data.remote.CastAccessMode
import com.beeregg2001.komorebi.data.remote.RemoteVolumeControlMode
import com.beeregg2001.komorebi.R
import androidx.compose.ui.res.stringResource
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
    const val REMOTE_VOLUME_CONTROL = 12
    const val COUNT = 13
}

private enum class DeepTvSubPage { ROOT, HOME_CHANNELS, REMOTE, TIF }

@Composable
fun DeepTvIntegrationSettingsContent(
    castMode: CastAccessMode,
    onCastModeChange: (CastAccessMode) -> Unit,
    volumeMode: RemoteVolumeControlMode,
    onVolumeModeChange: (RemoteVolumeControlMode) -> Unit,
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
        lockedByMainSystem -> stringResource(R.string.setting_text_f250ba4168c1)
        !supported -> stringResource(R.string.setting_text_12ea2ab16346)
        enabled -> "ON"
        else -> "OFF"
    }
    val tifStatusNote = when {
        lockedByMainSystem -> stringResource(R.string.setting_text_c90e01ea8eb0)
        !supported -> stringResource(R.string.setting_text_f79519f4d864)
        enabled -> stringResource(R.string.setting_text_825c730f281c)
        else -> stringResource(R.string.setting_text_c0aaad288c06)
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
            text = when (subPage) {
                DeepTvSubPage.ROOT -> stringResource(R.string.appstrings_settings_category_deep_tv)
                DeepTvSubPage.HOME_CHANNELS -> stringResource(R.string.setting_text_9f1693672a06)
                DeepTvSubPage.REMOTE -> stringResource(R.string.setting_text_d5b4aa33f748)
                DeepTvSubPage.TIF -> stringResource(R.string.setting_text_ef373d9a022a)
            },
            style = MaterialTheme.typography.headlineMedium,
            color = colors.textPrimary,
            fontWeight = FontWeight.Bold,
        )

        when (subPage) {
            DeepTvSubPage.ROOT -> {
                SettingsSection(stringResource(R.string.setting_text_355c14b75ae3)) {
                    SettingItem(
                        title = stringResource(R.string.setting_text_281da7dce794),
                        value = stringResource(effectiveBgMode.labelRes),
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
                                stringResource(R.string.setting_text_7bb246682f59)
                            BackgroundPlaybackMode.AUDIO_ONLY ->
                                stringResource(R.string.setting_text_178271c673fe)
                            BackgroundPlaybackMode.OFF ->
                                stringResource(R.string.setting_text_713556e33d75)
                        }
                    )
                }

                SettingsSection(stringResource(R.string.setting_text_47817daadb3b)) {
                    SettingItem(
                        title = stringResource(R.string.setting_text_9f1693672a06),
                        value = if (homeEnabledCount == 0) "OFF" else stringResource(R.string.setting_text_96b34b30f357 , homeEnabledCount),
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
                        title = stringResource(R.string.setting_text_d5b4aa33f748),
                        value = if (remoteEnabledCount == 0) "OFF" else stringResource(R.string.setting_text_8282ede77284 , remoteEnabledCount),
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
                        title = stringResource(R.string.setting_text_ef373d9a022a),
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

                SettingsSection(stringResource(R.string.setting_remote_control_section)) {
                    CastAccessSettings(
                        castMode, onCastModeChange,
                        modifier = Modifier.settingItemFocus(
                            requester = itemRs[DeepTvItemIndex.CAST_ACCESS],
                            sidebarR = sidebarR,
                            upR = hubTifR,
                            downR = itemRs[DeepTvItemIndex.REMOTE_VOLUME_CONTROL],
                        ),
                    )
                    RemoteVolumeControlSettings(
                        volumeMode, onVolumeModeChange,
                        modifier = Modifier.settingItemFocus(
                            requester = itemRs[DeepTvItemIndex.REMOTE_VOLUME_CONTROL],
                            sidebarR = sidebarR,
                            upR = itemRs[DeepTvItemIndex.CAST_ACCESS],
                            downR = FocusRequester.Cancel,
                        ),
                    )
                }
            }

            DeepTvSubPage.HOME_CHANNELS -> {
                SettingSubPageBackRow(
                    title = stringResource(R.string.setting_text_47744b35e704),
                    requester = backRowR,
                    sidebarR = sidebarR,
                    downR = itemRs[DeepTvItemIndex.WATCH_NEXT],
                    onClick = onClick,
                    onBack = ::returnToRoot,
                )

                SettingsSection(stringResource(R.string.setting_text_33a157759510)) {
                    val nextEpisodeDown = itemRs[DeepTvItemIndex.PREVIEW_LIVE]
                    SettingItem(
                        title = stringResource(R.string.setting_text_f90c4746e303),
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
                        title = stringResource(R.string.setting_text_b6a1b77b4a54),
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
                    SettingSectionNote(stringResource(R.string.setting_text_aa82ae19a68a))
                }

                SettingsSection(stringResource(R.string.setting_text_c05015265ced)) {
                    SettingItem(
                        title = stringResource(R.string.setting_text_35a4fbda3bf7),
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
                        title = stringResource(R.string.setting_text_65d005c80d79),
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
                    SettingSectionNote(stringResource(R.string.setting_text_fc8b8ad211db))
                }
            }

            DeepTvSubPage.REMOTE -> {
                SettingSubPageBackRow(
                    title = stringResource(R.string.setting_text_47744b35e704),
                    requester = backRowR,
                    sidebarR = sidebarR,
                    downR = itemRs[DeepTvItemIndex.REMOTE_KEYS],
                    onClick = onClick,
                    onBack = ::returnToRoot,
                )

                SettingsSection(stringResource(R.string.setting_text_d5b4aa33f748)) {
                    SettingItem(
                        title = stringResource(R.string.setting_text_a8ffabdc541a),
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
                        title = stringResource(R.string.setting_text_0ef2b13a6a1e),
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
                    SettingSectionNote(stringResource(R.string.setting_text_18ee461f6463))
                }
            }

            DeepTvSubPage.TIF -> {
                val toggleDown = if (expanded) itemRs[DeepTvItemIndex.TIF_SHOW_TUNERS] else FocusRequester.Cancel
                SettingSubPageBackRow(
                    title = stringResource(R.string.setting_text_47744b35e704),
                    requester = backRowR,
                    sidebarR = sidebarR,
                    downR = if (!lockedByMainSystem) itemRs[DeepTvItemIndex.TIF_TOGGLE] else toggleDown,
                    onClick = onClick,
                    onBack = ::returnToRoot,
                )

                SettingsSection(stringResource(R.string.setting_text_6f19f12d1e33)) {
                    SettingItem(
                        title = stringResource(R.string.setting_text_a04572253d6d),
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
                    SettingsSection(stringResource(R.string.setting_text_bb7ec3db7d9a)) {
                        SettingItem(
                            title = stringResource(R.string.setting_text_4d884ef9ff3d),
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
                            title = stringResource(R.string.setting_text_e977042bcd7b),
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
                            title = stringResource(R.string.setting_text_115ef1f8bee5),
                            value = stringResource(noSignalStyle.labelRes),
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

                    SettingsSection(stringResource(R.string.setting_text_6764940ace91)) {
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
