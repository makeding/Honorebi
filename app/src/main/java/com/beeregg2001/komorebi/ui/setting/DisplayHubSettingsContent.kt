@file:OptIn(ExperimentalComposeUiApi::class)

package com.beeregg2001.komorebi.ui.setting

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.GridOn
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.VideoSettings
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
import com.beeregg2001.komorebi.ui.theme.KomorebiTheme

internal enum class DisplayHubSubPage {
    ROOT,
    APPEARANCE,
    HOME,
    LAUNCHER,
    EPG,
    RECORDING,
}

@Composable
internal fun DisplayHubSettingsContent(
    firstRowR: FocusRequester,
    appearanceFirstR: FocusRequester,
    sidebarR: FocusRequester,
    scrollState: ScrollState,
    isDialogOpen: Boolean,
    appearanceSummary: String,
    homeSummary: String,
    launcherSummary: String,
    epgSummary: String,
    recordingSummary: String,
    onClick: (FocusRequester) -> Unit,
    appearanceContent: @Composable (backR: FocusRequester, onBack: () -> Unit) -> Unit,
    homeContent: @Composable (backR: FocusRequester, onBack: () -> Unit) -> Unit,
    launcherContent: @Composable (backR: FocusRequester, onBack: () -> Unit) -> Unit,
    epgContent: @Composable (backR: FocusRequester, onBack: () -> Unit) -> Unit,
    recordingContent: @Composable (backR: FocusRequester, onBack: () -> Unit) -> Unit,
) {
    val colors = KomorebiTheme.colors
    var subPage by remember { mutableStateOf(DisplayHubSubPage.ROOT) }
    var navigating by remember { mutableStateOf(false) }
    var originIndex by remember { mutableIntStateOf(0) }

    val homeHubR = remember { FocusRequester() }
    val launcherHubR = remember { FocusRequester() }
    val epgHubR = remember { FocusRequester() }
    val recordingHubR = remember { FocusRequester() }
    val backRowR = remember { FocusRequester() }

    val hubRequesters = listOf(firstRowR, homeHubR, launcherHubR, epgHubR, recordingHubR)

    fun openSubPage(target: DisplayHubSubPage, index: Int) {
        originIndex = index
        subPage = target
        navigating = true
    }

    fun returnToRoot() {
        subPage = DisplayHubSubPage.ROOT
        navigating = true
    }

    LaunchedEffect(subPage) {
        if (!navigating) return@LaunchedEffect
        scrollState.scrollTo(0)
        withFrameNanos { }
        val target = if (subPage == DisplayHubSubPage.ROOT) {
            hubRequesters.getOrElse(originIndex) { firstRowR }
        } else {
            backRowR
        }
        target.safeRequestFocus("DisplayHub_Navigate")
        navigating = false
    }

    Column(
        modifier = Modifier.handleSettingBackKey(enabled = subPage != DisplayHubSubPage.ROOT && !isDialogOpen) {
            returnToRoot()
        },
        verticalArrangement = Arrangement.spacedBy(24.dp),
    ) {
        when (subPage) {
            DisplayHubSubPage.ROOT -> {
                Text(
                    text = "画面・外観",
                    style = MaterialTheme.typography.headlineMedium,
                    color = colors.textPrimary,
                    fontWeight = FontWeight.Bold,
                )

                SettingsSection("外観・スクリーンセーバー") {
                    SettingItem(
                        title = "テーマ・表示",
                        value = appearanceSummary,
                        icon = Icons.Default.Palette,
                        modifier = Modifier.settingItemFocus(
                            requester = firstRowR,
                            sidebarR = sidebarR,
                            upR = FocusRequester.Cancel,
                            downR = homeHubR,
                        ),
                        onClick = {
                            onClick(firstRowR)
                            openSubPage(DisplayHubSubPage.APPEARANCE, 0)
                        },
                    )
                }

                SettingsSection("各画面の表示") {
                    SettingItem(
                        title = "ホーム画面",
                        value = homeSummary,
                        icon = Icons.Default.Home,
                        modifier = Modifier.settingItemFocus(
                            requester = homeHubR,
                            sidebarR = sidebarR,
                            upR = firstRowR,
                            downR = launcherHubR,
                        ),
                        onClick = {
                            onClick(homeHubR)
                            openSubPage(DisplayHubSubPage.HOME, 1)
                        },
                    )
                    SettingItem(
                        title = "ランチャー",
                        value = launcherSummary,
                        icon = Icons.Default.Apps,
                        modifier = Modifier.settingItemFocus(
                            requester = launcherHubR,
                            sidebarR = sidebarR,
                            upR = homeHubR,
                            downR = epgHubR,
                        ),
                        onClick = {
                            onClick(launcherHubR)
                            openSubPage(DisplayHubSubPage.LAUNCHER, 2)
                        },
                    )
                    SettingItem(
                        title = "番組表（EPG）",
                        value = epgSummary,
                        icon = Icons.Default.GridOn,
                        modifier = Modifier.settingItemFocus(
                            requester = epgHubR,
                            sidebarR = sidebarR,
                            upR = launcherHubR,
                            downR = recordingHubR,
                        ),
                        onClick = {
                            onClick(epgHubR)
                            openSubPage(DisplayHubSubPage.EPG, 3)
                        },
                    )
                    SettingItem(
                        title = "録画リスト",
                        value = recordingSummary,
                        icon = Icons.Default.VideoSettings,
                        modifier = Modifier.settingItemFocus(
                            requester = recordingHubR,
                            sidebarR = sidebarR,
                            upR = epgHubR,
                            downR = FocusRequester.Cancel,
                        ),
                        onClick = {
                            onClick(recordingHubR)
                            openSubPage(DisplayHubSubPage.RECORDING, 4)
                        },
                    )
                }
            }

            DisplayHubSubPage.APPEARANCE -> {
                SettingSubPageBackRow(
                    title = "画面・外観に戻る",
                    requester = backRowR,
                    sidebarR = sidebarR,
                    downR = appearanceFirstR,
                    onClick = onClick,
                    onBack = ::returnToRoot,
                )
                appearanceContent(backRowR, ::returnToRoot)
            }

            DisplayHubSubPage.HOME -> {
                SettingSubPageBackRow(
                    title = "画面・外観に戻る",
                    requester = backRowR,
                    sidebarR = sidebarR,
                    downR = FocusRequester.Default,
                    onClick = onClick,
                    onBack = ::returnToRoot,
                )
                homeContent(backRowR, ::returnToRoot)
            }

            DisplayHubSubPage.LAUNCHER -> {
                SettingSubPageBackRow(
                    title = "画面・外観に戻る",
                    requester = backRowR,
                    sidebarR = sidebarR,
                    downR = FocusRequester.Default,
                    onClick = onClick,
                    onBack = ::returnToRoot,
                )
                launcherContent(backRowR, ::returnToRoot)
            }

            DisplayHubSubPage.EPG -> {
                SettingSubPageBackRow(
                    title = "画面・外観に戻る",
                    requester = backRowR,
                    sidebarR = sidebarR,
                    downR = FocusRequester.Default,
                    onClick = onClick,
                    onBack = ::returnToRoot,
                )
                epgContent(backRowR, ::returnToRoot)
            }

            DisplayHubSubPage.RECORDING -> {
                SettingSubPageBackRow(
                    title = "画面・外観に戻る",
                    requester = backRowR,
                    sidebarR = sidebarR,
                    downR = FocusRequester.Default,
                    onClick = onClick,
                    onBack = ::returnToRoot,
                )
                recordingContent(backRowR, ::returnToRoot)
            }
        }
    }
}
