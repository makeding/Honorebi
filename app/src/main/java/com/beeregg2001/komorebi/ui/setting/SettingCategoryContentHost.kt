@file:OptIn(ExperimentalComposeUiApi::class, ExperimentalTvMaterial3Api::class)

package com.beeregg2001.komorebi.ui.setting

import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.runtime.Composable
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalConfiguration
import androidx.tv.material3.ExperimentalTvMaterial3Api
import com.beeregg2001.komorebi.data.SettingsRepository
import com.beeregg2001.komorebi.data.model.Channel
import com.beeregg2001.komorebi.data.model.StreamQuality
import com.beeregg2001.komorebi.viewmodel.ChannelViewModel
import com.beeregg2001.komorebi.viewmodel.ProfileUiState
import com.beeregg2001.komorebi.viewmodel.ProfileViewModel
import com.beeregg2001.komorebi.viewmodel.SettingsViewModel
import java.io.File

@OptIn(ExperimentalFoundationApi::class)
internal object AppInfoBringIntoViewSpec : BringIntoViewSpec {
    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float =
        when {
            offset < 0f -> offset
            offset + size > containerSize -> offset + size - containerSize
            else -> 0f
        }
}

internal fun resolveSettingThemeSeason(themeName: String): String = when (themeName) {
    "SPRING", "SPRING_LIGHT" -> "SPRING"
    "SUMMER", "SUMMER_LIGHT" -> "SUMMER"
    "AUTUMN", "AUTUMN_LIGHT" -> "AUTUMN"
    "WINTER_DARK", "WINTER_LIGHT" -> "WINTER"
    "EPG_BLUE", "EPG_BLUE_LIGHT" -> "BLUE"
    "KOMOREBI", "KOMOREBI_DAY", "KOMOREBI_NIGHT" -> "KOMOREBI"
    "KYLE", "KYLE_DAY", "KYLE_NIGHT" -> "KYLE"
    else -> "DEFAULT"
}

internal fun isLightSettingTheme(themeName: String): Boolean =
    themeName.contains("LIGHT") || themeName == "HIGHTONE"

@RequiresApi(Build.VERSION_CODES.O)
@Composable
internal fun ColumnScope.SettingCategoryContentHost(
    activeCategory: SettingsCategory,
    controller: SettingNavigationController,
    prefs: SettingPreferences,
    repository: SettingsRepository,
    viewModel: SettingsViewModel,
    channelViewModel: ChannelViewModel,
    profileViewModel: ProfileViewModel,
    profileUiState: ProfileUiState,
    profileAvatarFiles: Map<String, File>,
    profileMemberRs: List<FocusRequester>,
    onOpenProfilePicker: () -> Unit,
    mainScrollState: ScrollState,
    flatChannels: List<Channel>,
    availableQualities: List<StreamQuality>,
    playerUiMode: String,
    autoCmSkip: String,
    recordedSeekStepSeconds: Int,
    preferOriginalMpegTs: String,
    receiveBetaUpdates: Boolean,
    debugMenuEnabled: Boolean,
    playerDrmEnabled: Boolean,
    honomiUserName: String?,
    onHonomiAccountClick: () -> Unit,
    homeEnvironment: HomeEnvironment,
    isDefaultHome: Boolean,
    onRefreshDefaultHome: () -> Unit,
    tifSupported: Boolean,
    pipSupported: Boolean,
    screensaverEnabled: Boolean,
    screensaverShowUpcoming: Boolean,
    screensaverTimeout: Int,
    screensaverPlayerTimeout: Int,
    screensaverPlayerStyle: String,
    playerEndSleepMinutes: Int,
    screensaverSleepMinutes: Int = 0,
    noSignalAllowSleep: Boolean = false,
    screensaverInterval: Int,
    screensaverTransition: String,
    screensaverImageCount: Int,
    batchItemRs: List<FocusRequester>,
    smbItemRs: List<FocusRequester>,
    onClearLastChannel: () -> Unit,
    onClearWatchHistory: (includeCloud: Boolean) -> Unit,
    onOpenWhatsNew: () -> Unit,
) {
    // Recompose category sections when locale/config changes.
    LocalConfiguration.current
    val requireOwnerGuard: (() -> Unit) -> Unit = { action ->
        if (profileUiState.canModifyOwnerProtected) {
            action()
        } else {
            controller.activeDialog = SettingDialogState.OwnerGuard(onAuthorized = action)
        }
    }

    when (activeCategory) {
        SettingsCategory.PROFILE -> ProfileCategorySection(
            controller = controller,
            prefs = prefs,
            profileViewModel = profileViewModel,
            profileUiState = profileUiState,
            profileAvatarFiles = profileAvatarFiles,
            profileMemberRs = profileMemberRs,
            onOpenProfilePicker = onOpenProfilePicker,
            onHonomiAccountClick = onHonomiAccountClick,
            requireOwnerGuard = requireOwnerGuard,
        )

        SettingsCategory.GENERAL -> GeneralCategorySection(
            controller = controller,
            prefs = prefs,
            repository = repository,
            viewModel = viewModel,
            flatChannels = flatChannels,
        )

        SettingsCategory.CONNECTION -> ConnectionCategorySection(
            controller = controller,
            prefs = prefs,
            repository = repository,
            viewModel = viewModel,
            channelViewModel = channelViewModel,
            profileViewModel = profileViewModel,
            profileUiState = profileUiState,
            mainScrollState = mainScrollState,
            honomiUserName = honomiUserName,
            onHonomiAccountClick = onHonomiAccountClick,
            smbItemRs = smbItemRs,
            requireOwnerGuard = requireOwnerGuard,
        )

        SettingsCategory.DEEP_TV -> DeepTvCategorySection(
            controller = controller,
            prefs = prefs,
            repository = repository,
            viewModel = viewModel,
            channelViewModel = channelViewModel,
            mainScrollState = mainScrollState,
            tifSupported = tifSupported,
            pipSupported = pipSupported,
            requireOwnerGuard = requireOwnerGuard,
        )

        SettingsCategory.PLAYBACK -> PlaybackCategorySection(
            controller = controller,
            prefs = prefs,
            repository = repository,
            availableQualities = availableQualities,
            playerUiMode = playerUiMode,
            autoCmSkip = autoCmSkip,
            recordedSeekStepSeconds = recordedSeekStepSeconds,
            preferOriginalMpegTs = preferOriginalMpegTs,
        )

        SettingsCategory.DATA_BROADCASTING -> DataBroadcastingCategorySection(
            controller = controller,
            prefs = prefs,
            repository = repository,
        )

        SettingsCategory.DISPLAY -> DisplayCategorySection(
            controller = controller,
            prefs = prefs,
            repository = repository,
            viewModel = viewModel,
            mainScrollState = mainScrollState,
            homeEnvironment = homeEnvironment,
            isDefaultHome = isDefaultHome,
            onRefreshDefaultHome = onRefreshDefaultHome,
            screensaverEnabled = screensaverEnabled,
            screensaverShowUpcoming = screensaverShowUpcoming,
            screensaverTimeout = screensaverTimeout,
            screensaverPlayerTimeout = screensaverPlayerTimeout,
            screensaverPlayerStyle = screensaverPlayerStyle,
            playerEndSleepMinutes = playerEndSleepMinutes,
            screensaverSleepMinutes = screensaverSleepMinutes,
            noSignalAllowSleep = noSignalAllowSleep,
            screensaverInterval = screensaverInterval,
            screensaverTransition = screensaverTransition,
            screensaverImageCount = screensaverImageCount,
            batchItemRs = batchItemRs,
        )

        SettingsCategory.COMMENT -> CommentCategorySection(
            controller = controller,
            prefs = prefs,
            repository = repository,
        )

        SettingsCategory.CACHE -> CacheCategorySection(
            controller = controller,
            viewModel = viewModel,
            profileViewModel = profileViewModel,
            onClearLastChannel = onClearLastChannel,
            onClearWatchHistory = onClearWatchHistory,
        )

        SettingsCategory.APP_INFO -> AppInfoCategorySection(
            controller = controller,
            repository = repository,
            viewModel = viewModel,
            mainScrollState = mainScrollState,
            receiveBetaUpdates = receiveBetaUpdates,
            debugMenuEnabled = debugMenuEnabled,
            onOpenWhatsNew = onOpenWhatsNew,
        )

        SettingsCategory.DEBUG -> DebugCategorySection(
            controller = controller,
            repository = repository,
            mainScrollState = mainScrollState,
            playerDrmEnabled = playerDrmEnabled,
        )
    }
}
