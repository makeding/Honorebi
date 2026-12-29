@file:OptIn(ExperimentalComposeUiApi::class)

package com.beeregg2001.komorebi.ui.setting

import android.content.pm.PackageManager
import android.content.Context
import com.beeregg2001.komorebi.R
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.tv.material3.ExperimentalTvMaterial3Api
import com.beeregg2001.komorebi.data.SettingsRepository
import com.beeregg2001.komorebi.data.resolveSettingsRepository
import com.beeregg2001.komorebi.data.model.DeviceAuthRequest
import com.beeregg2001.komorebi.data.repository.tif.TifInput
import com.beeregg2001.komorebi.ui.home.LocalUpgradeTourActive
import com.beeregg2001.komorebi.viewmodel.ChannelViewModel
import com.beeregg2001.komorebi.viewmodel.ProfileViewModel
import com.beeregg2001.komorebi.viewmodel.SettingsViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal fun timeFormatOptions(context: Context) = listOf(
    context.getString(R.string.setting_time_format_28h) to "28H",
    context.getString(R.string.setting_time_format_24h) to "24H",
    context.getString(R.string.setting_time_format_12h) to "12H"
)

internal const val SETTING_CATEGORY_COALESCE_MS = 200L

@Composable
internal fun SettingsInitialFocusEffect(
    onRequestInitialFocus: suspend () -> Unit,
) {
    val isUpgradeTourActive = LocalUpgradeTourActive.current
    val currentOnRequestInitialFocus by rememberUpdatedState(onRequestInitialFocus)
    var hasAppliedInitialFocus by remember { mutableStateOf(false) }
    LaunchedEffect(isUpgradeTourActive) {
        if (isUpgradeTourActive || hasAppliedInitialFocus) return@LaunchedEffect
        hasAppliedInitialFocus = true
        currentOnRequestInitialFocus()
    }
}

@RequiresApi(Build.VERSION_CODES.O)
@OptIn(ExperimentalTvMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun SettingsScreen(
    onBack: () -> Unit,
    onClearLastChannel: () -> Unit = {},
    onClearWatchHistory: (Boolean) -> Unit = {},
    destination: SettingsDestination = SettingsDestination.Default,
    onOpenWhatsNew: () -> Unit = {},
    onOpenProfilePicker: () -> Unit = {},
    onSwitchAndLinkProfile: (String) -> Unit = {},
    viewModel: SettingsViewModel = hiltViewModel(),
    channelViewModel: ChannelViewModel = hiltViewModel(),
    profileViewModel: ProfileViewModel = hiltViewModel(),
) {
    SettingsMenuScreen(
        onBack = onBack,
        onClearLastChannel = onClearLastChannel,
        onClearWatchHistory = onClearWatchHistory,
        destination = destination,
        onOpenWhatsNew = onOpenWhatsNew,
        onOpenProfilePicker = onOpenProfilePicker,
        onSwitchAndLinkProfile = onSwitchAndLinkProfile,
        viewModel = viewModel,
        channelViewModel = channelViewModel,
        profileViewModel = profileViewModel,
    )
}

@RequiresApi(Build.VERSION_CODES.O)
@OptIn(ExperimentalTvMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
private fun SettingsMenuScreen(
    onBack: () -> Unit,
    onClearLastChannel: () -> Unit = {},
    onClearWatchHistory: (Boolean) -> Unit = {},
    destination: SettingsDestination = SettingsDestination.Default,
    onOpenWhatsNew: () -> Unit = {},
    onOpenProfilePicker: () -> Unit = {},
    onSwitchAndLinkProfile: (String) -> Unit = {},
    viewModel: SettingsViewModel,
    channelViewModel: ChannelViewModel,
    profileViewModel: ProfileViewModel,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val repository = remember(context) { resolveSettingsRepository(context) }
    val homeEnvironment = remember(context) { LauncherEnvironmentDetector.detect(context) }
    var isDefaultHome by remember { mutableStateOf(false) }

    val prefs = rememberSettingPreferences(repository)
    val controller = rememberSettingNavigationController(destination)
    val debugMenuEnabled by viewModel.debugMenuEnabled.collectAsStateWithLifecycle()
    val playerDrmEnabled by viewModel.playerDrmEnabled.collectAsStateWithLifecycle()
    val sidebarRows = remember(debugMenuEnabled) { buildSettingSidebarRows(debugMenuEnabled) }

    val receiveBetaUpdates by viewModel.receiveBetaUpdates.collectAsStateWithLifecycle()
    val playerUiMode by viewModel.playerUiMode.collectAsStateWithLifecycle()
    val autoCmSkip by viewModel.autoCmSkip.collectAsStateWithLifecycle()
    val recordedSeekStepSeconds by viewModel.recordedSeekStepSeconds.collectAsStateWithLifecycle()
    val preferOriginalMpegTs by viewModel.preferOriginalMpegTs.collectAsStateWithLifecycle()
    val availableQualities by viewModel.availableQualities.collectAsStateWithLifecycle()
    val honomiSession by viewModel.honomiSession.collectAsStateWithLifecycle()
    val honomiLoginInProgress by viewModel.honomiLoginInProgress.collectAsStateWithLifecycle()
    val screensaverEnabled by viewModel.screensaverEnabled.collectAsStateWithLifecycle()
    val screensaverShowUpcoming by viewModel.screensaverShowUpcoming.collectAsStateWithLifecycle()
    val screensaverTimeout by viewModel.screensaverTimeoutMinutes.collectAsStateWithLifecycle()
    val screensaverPlayerTimeout by viewModel.screensaverPlayerTimeoutMinutes.collectAsStateWithLifecycle()
    val screensaverPlayerStyle by viewModel.screensaverPlayerStyle.collectAsStateWithLifecycle()
    val playerEndSleepMinutes by viewModel.playerEndSleepMinutes.collectAsStateWithLifecycle()
    val screensaverSleepMinutes by viewModel.screensaverSleepMinutes.collectAsStateWithLifecycle()
    val noSignalAllowSleep by viewModel.noSignalAllowSleep.collectAsStateWithLifecycle()
    val screensaverInterval by viewModel.screensaverIntervalSeconds.collectAsStateWithLifecycle()
    val screensaverTransition by viewModel.screensaverTransition.collectAsStateWithLifecycle()
    val screensaverImages by viewModel.screensaverImageUris.collectAsStateWithLifecycle()
    val groupedChannels by channelViewModel.groupedChannels.collectAsStateWithLifecycle()
    val flatChannels = remember(groupedChannels) { groupedChannels.values.flatten() }

    var honomiLoginError by remember { mutableStateOf<String?>(null) }
    var honomiPairing by remember { mutableStateOf<DeviceAuthRequest?>(null) }

    val tifSupported by produceState(false, context) {
        value = withContext(Dispatchers.IO) { TifInput.isSupported(context) }
    }
    val pipSupported by produceState(false, context) {
        value = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            context.packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)
    }

    val batchItemRs =
        remember(prefs.postRecordingBatchList) { List(prefs.postRecordingBatchList.size) { FocusRequester() } }
    val smbItemRs =
        remember(prefs.smbServerList) { List(prefs.smbServerList.size) { FocusRequester() } }
    val profileUiState by profileViewModel.uiState.collectAsStateWithLifecycle()
    val profileAvatarFiles = remember(profileUiState.profiles) {
        profileUiState.profiles.associate { profile ->
            profile.id to profileViewModel.avatarManager.avatarFile(profile.id)
        }
    }
    val profileMemberRs =
        remember(profileUiState.profiles.size) { List(profileUiState.profiles.size) { FocusRequester() } }

    DisposableEffect(profileViewModel) {
        onDispose { profileViewModel.clearOwnerElevation() }
    }

    val mainScrollState = rememberScrollState()
    val sidebarScrollState = rememberScrollState()
    val closeDialog = { controller.closeDialog(scope) }

    SettingScaffold(
        controller = controller,
        destination = destination,
        sidebarRows = sidebarRows,
        mainScrollState = mainScrollState,
        sidebarScrollState = sidebarScrollState,
        onCloseDialog = closeDialog,
        onBack = {
            profileViewModel.clearOwnerElevation()
            onBack()
        },
        categoryContent = { activeCategory ->
            SettingCategoryContentHost(
                activeCategory = activeCategory,
                controller = controller,
                prefs = prefs,
                repository = repository,
                viewModel = viewModel,
                channelViewModel = channelViewModel,
                profileViewModel = profileViewModel,
                profileUiState = profileUiState,
                profileAvatarFiles = profileAvatarFiles,
                profileMemberRs = profileMemberRs,
                onOpenProfilePicker = onOpenProfilePicker,
                mainScrollState = mainScrollState,
                flatChannels = flatChannels,
                availableQualities = availableQualities,
                playerUiMode = playerUiMode,
                autoCmSkip = autoCmSkip,
                recordedSeekStepSeconds = recordedSeekStepSeconds,
                preferOriginalMpegTs = preferOriginalMpegTs,
                receiveBetaUpdates = receiveBetaUpdates,
                debugMenuEnabled = debugMenuEnabled,
                playerDrmEnabled = playerDrmEnabled,
                honomiUserName = honomiSession?.userName,
                onHonomiAccountClick = {
                    if (honomiSession == null) {
                        honomiLoginError = null
                        honomiPairing = null
                        controller.activeDialog = SettingDialogState.HonomiLogin
                    } else {
                        controller.activeDialog = SettingDialogState.HonomiLogout
                    }
                },
                homeEnvironment = homeEnvironment,
                isDefaultHome = isDefaultHome,
                onRefreshDefaultHome = {
                    isDefaultHome = LauncherEnvironmentDetector.isDefaultHome(context)
                },
                tifSupported = tifSupported,
                pipSupported = pipSupported,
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
                screensaverImageCount = screensaverImages.size,
                batchItemRs = batchItemRs,
                smbItemRs = smbItemRs,
                onClearLastChannel = onClearLastChannel,
                onClearWatchHistory = onClearWatchHistory,
                onOpenWhatsNew = onOpenWhatsNew,
            )
        },
        dialogsContent = {
            SettingDialogsHost(
                controller = controller,
                prefs = prefs,
                repository = repository,
                viewModel = viewModel,
                profileViewModel = profileViewModel,
                profileUiState = profileUiState,
                profileAvatarFiles = profileAvatarFiles,
                onSwitchAndLinkProfile = onSwitchAndLinkProfile,
                homeEnvironment = homeEnvironment,
                isDefaultHome = isDefaultHome,
                screensaverImages = screensaverImages,
                screensaverTransition = screensaverTransition,
                screensaverShowUpcoming = screensaverShowUpcoming,
                screensaverPlayerStyle = screensaverPlayerStyle,
                honomiLoginInProgress = honomiLoginInProgress,
                honomiLoginError = honomiLoginError,
                onHonomiLoginErrorChange = { honomiLoginError = it },
                honomiPairing = honomiPairing,
                onHonomiPairingChange = { honomiPairing = it },
                onCloseDialog = closeDialog,
            )
        },
    )
}
