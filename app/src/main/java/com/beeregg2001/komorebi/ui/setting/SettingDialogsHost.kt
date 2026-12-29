@file:OptIn(ExperimentalComposeUiApi::class, ExperimentalTvMaterial3Api::class)

package com.beeregg2001.komorebi.ui.setting

import com.beeregg2001.komorebi.R
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.tv.material3.ExperimentalTvMaterial3Api
import com.beeregg2001.komorebi.data.SettingsRepository
import com.beeregg2001.komorebi.data.model.DeviceAuthRequest
import com.beeregg2001.komorebi.ui.components.LocalShowToast
import com.beeregg2001.komorebi.ui.profile.OwnerGuardDialog
import com.beeregg2001.komorebi.ui.profile.ProfileEditDialog
import com.beeregg2001.komorebi.ui.screensaver.PlayerScreensaverContent
import com.beeregg2001.komorebi.ui.screensaver.ScreensaverContent
import com.beeregg2001.komorebi.ui.screensaver.rememberUpcomingRecordings
import com.beeregg2001.komorebi.viewmodel.ProfileUiState
import com.beeregg2001.komorebi.viewmodel.ProfileViewModel
import com.beeregg2001.komorebi.viewmodel.SettingsViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File

@Composable
internal fun BoxScope.SettingDialogsHost(
    controller: SettingNavigationController,
    prefs: SettingPreferences,
    repository: SettingsRepository,
    viewModel: SettingsViewModel,
    profileViewModel: ProfileViewModel,
    profileUiState: ProfileUiState,
    profileAvatarFiles: Map<String, File>,
    onSwitchAndLinkProfile: (String) -> Unit,
    homeEnvironment: HomeEnvironment,
    isDefaultHome: Boolean,
    screensaverImages: List<String>,
    screensaverTransition: String,
    screensaverShowUpcoming: Boolean,
    screensaverPlayerStyle: String,
    honomiLoginInProgress: Boolean,
    honomiLoginError: String?,
    onHonomiLoginErrorChange: (String?) -> Unit,
    honomiPairing: DeviceAuthRequest?,
    onHonomiPairingChange: (DeviceAuthRequest?) -> Unit,
    onCloseDialog: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val showToast = LocalShowToast.current

    // --- ダイアログ表示制御 ---
    LaunchedEffect(controller.activeDialog, honomiPairing) {
        val pairing = honomiPairing ?: return@LaunchedEffect
        if (controller.activeDialog !is SettingDialogState.HonomiLogin) return@LaunchedEffect
        val deadline = System.currentTimeMillis() + pairing.expiresIn * 1000L
        while (System.currentTimeMillis() < deadline && controller.activeDialog is SettingDialogState.HonomiLogin) {
            delay(pairing.interval * 1000L)
            viewModel.pollHonomiPairing(pairing)
                .onSuccess { session ->
                    if (session != null) {
                        showToast(context.getString(R.string.setting_text_fdd41cfc8917 , session.userName))
                        onCloseDialog()
                        return@LaunchedEffect
                    }
                }
                .onFailure {
                    onHonomiLoginErrorChange(it.message ?: context.getString(R.string.setting_text_9f58eb72cb23))
                    return@LaunchedEffect
                }
        }
        if (controller.activeDialog is SettingDialogState.HonomiLogin) {
            onHonomiLoginErrorChange(context.getString(R.string.setting_text_a1a46e8309f3))
        }
    }

    when (val state = controller.activeDialog) {
        is SettingDialogState.HonomiLogout -> HonomiLogoutDialog(
            onConfirm = {
                viewModel.logoutHonomi()
                showToast(context.getString(R.string.setting_text_55841cd424b0))
                onCloseDialog()
            },
            onDismiss = { onCloseDialog() },
        )

        is SettingDialogState.Input -> InputDialog(
            state.title,
            state.initialValue,
            { onCloseDialog() },
            { state.onConfirm(it); onCloseDialog() },
        )

        is SettingDialogState.JellyfinConnection -> JellyfinConnectionDialog(
            initialUrl = prefs.jellyfinUrl,
            initialUsername = prefs.jellyfinUsername,
            isConnected = prefs.jellyfinEnabled && prefs.jellyfinUrl.isNotBlank() && prefs.jellyfinAccessToken.isNotBlank(),
            onDismiss = { onCloseDialog() },
            onConnect = { url, username, password, apiToken ->
                viewModel.connectJellyfin(url, username, password, apiToken).map {
                    showToast(context.getString(R.string.setting_text_b2b7d89f62e5))
                }
            },
            onDisconnect = {
                viewModel.disconnectJellyfin()
                showToast(context.getString(R.string.setting_text_e27201673bde))
            },
            onQuickStart = { viewModel.startJellyfinQuickConnect(it) },
            onQuickPoll = { viewModel.pollJellyfinQuickConnect(it) },
        )

        is SettingDialogState.BatchInput -> BatchInputDialog(
            { onCloseDialog() },
            { n, p -> state.onConfirm(n, p); onCloseDialog() },
        )

        is SettingDialogState.Selection -> SelectionDialog(
            state.title,
            state.options,
            state.current,
            { onCloseDialog() },
            { state.onSelect(it); onCloseDialog() },
        )

        is SettingDialogState.MultiSelection -> MultiSelectionDialog(
            state.title,
            state.options,
            state.currentSelections,
            { onCloseDialog() },
            { state.onConfirm(it); onCloseDialog() },
        )

        is SettingDialogState.ConfirmClear -> ConfirmClearDialog(
            title = state.title,
            message = state.message,
            confirmButtonText = state.confirmButtonText,
            confirmRole = state.confirmRole,
            onConfirm = { state.onConfirm(); onCloseDialog() },
            onDismiss = { onCloseDialog() },
        )

        is SettingDialogState.ClearWatchHistory -> com.beeregg2001.komorebi.ui.home.components.ClearAllWatchHistoryDialog(
            isHonomiLoggedIn = state.isHonomiLoggedIn,
            onClearLocalOnly = {
                state.onClearLocalOnly()
                onCloseDialog()
            },
            onClearLocalAndCloud = {
                state.onClearLocalAndCloud()
                onCloseDialog()
            },
            onDismiss = { onCloseDialog() },
        )

        is SettingDialogState.Licenses -> OpenSourceLicensesScreen(onBack = { onCloseDialog() })

        is SettingDialogState.LinkQr -> LinkQrDialog(
            state.title,
            state.url,
            { onCloseDialog() },
        )

        is SettingDialogState.DeviceCapabilities -> DeviceCapabilitiesScreen(onBack = { onCloseDialog() })

        is SettingDialogState.DefaultHomeGuide -> DefaultHomeGuideDialog(
            environment = homeEnvironment,
            isDefaultHome = isDefaultHome,
            onOpenHomeSettings = {
                if (!LauncherEnvironmentDetector.openHomeSettings(context)) {
                    showToast(context.getString(R.string.setting_text_f594e91677c2))
                }
                onCloseDialog()
            },
            onDismiss = { onCloseDialog() },
        )

        is SettingDialogState.HonomiLogin -> HonomiLoginDialog(
            honomiLoginInProgress,
            honomiLoginError,
            { if (!honomiLoginInProgress) onCloseDialog() },
            {
                scope.launch {
                    viewModel.createHonomiPairing()
                        .onSuccess { onHonomiPairingChange(it) }
                        .onFailure { onHonomiLoginErrorChange(it.message ?: context.getString(R.string.setting_text_2b0acc0fe74d)) }
                }
            },
            honomiPairing,
            honomiPairing?.verificationUrl,
        )

        is SettingDialogState.ConnectionSetup -> {
            val localIp by viewModel.localIpAddress.collectAsStateWithLifecycle()
            val setupState by viewModel.connectionSetupState.collectAsStateWithLifecycle()
            ConnectionSetupDialog(
                title = context.getString(R.string.setting_text_dc73db9aa018),
                serverIp = localIp,
                state = setupState,
                onStart = { viewModel.startConnectionSetup(state.source) },
                onStop = { viewModel.stopGeminiLocalServer() },
                onDismiss = { onCloseDialog() },
                onManualInput = { onCloseDialog() },
            )
        }

        is SettingDialogState.ScreensaverWebSetup -> {
            val localIp by viewModel.localIpAddress.collectAsStateWithLifecycle()
            val setupState by viewModel.connectionSetupState.collectAsStateWithLifecycle()
            ScreensaverWebSetupDialog(
                serverIp = localIp,
                state = setupState,
                savedImageCount = screensaverImages.size,
                onStart = { viewModel.startScreensaverSetup() },
                onStop = { viewModel.stopGeminiLocalServer() },
                onDismiss = { onCloseDialog() },
            )
        }

        is SettingDialogState.GeminiSetup -> {
            val localIp by viewModel.localIpAddress.collectAsStateWithLifecycle()
            GeminiSetupDialog(
                prefs.geminiApiKey,
                localIp,
                { viewModel.startGeminiLocalServer() },
                { viewModel.stopGeminiLocalServer() },
                { onCloseDialog() },
                {
                    viewModel.stopGeminiLocalServer()
                    controller.activeDialog = SettingDialogState.Input(
                        "Gemini API Key",
                        prefs.geminiApiKey,
                    ) { key ->
                        scope.launch {
                            repository.saveString(
                                SettingsRepository.GEMINI_API_KEY,
                                key,
                            )
                        }
                    }
                },
                {
                    viewModel.stopGeminiLocalServer()
                    scope.launch {
                        repository.saveString(
                            SettingsRepository.GEMINI_API_KEY,
                            "",
                        )
                    }
                    onCloseDialog()
                },
            )
        }

        is SettingDialogState.SmbAction -> SelectionDialog(
            title = context.getString(R.string.setting_text_b58a7c54b58f , state.target.name),
            options = listOf(context.getString(R.string.setting_text_8ffaf0b96be4) to "EDIT", context.getString(R.string.setting_text_90d855b1e410) to "DELETE"),
            current = "",
            onDismiss = { onCloseDialog() },
            onSelect = { action ->
                if (action == "EDIT") {
                    controller.activeDialog = SettingDialogState.SmbSetup(state.target)
                } else if (action == "DELETE") {
                    controller.activeDialog = SettingDialogState.ConfirmClear(
                        context.getString(R.string.setting_text_57d60761dd2f),
                        context.getString(R.string.setting_text_553120ac1f50 , state.target.name),
                    ) {
                        viewModel.deleteSmbServer(
                            serverId = state.target.id,
                            ownerElevated = profileUiState.canModifyOwnerProtected,
                        )
                    }
                }
            },
        )

        is SettingDialogState.SmbSetup -> {
            val localIp by viewModel.localIpAddress.collectAsStateWithLifecycle()
            val setupState by viewModel.connectionSetupState.collectAsStateWithLifecycle()
            ConnectionSetupDialog(
                title = context.getString(R.string.setting_text_52ca74314ef6),
                serverIp = localIp,
                state = setupState,
                onStart = { viewModel.startConnectionSetup() },
                onStop = { viewModel.stopGeminiLocalServer() },
                onDismiss = { onCloseDialog() },
                onManualInput = {
                    viewModel.stopGeminiLocalServer()
                    controller.activeDialog = SettingDialogState.SmbManualInput(
                        target = state.target,
                        canShareWithOthers = profileUiState.canModifyOwnerProtected,
                        ownerProfileId = profileUiState.activeProfile.id,
                    ) { server ->
                        viewModel.saveSmbServer(
                            server = server,
                            ownerElevated = profileUiState.canModifyOwnerProtected,
                        )
                    }
                },
            )
        }

        is SettingDialogState.SmbManualInput -> {
            SmbManualInputDialog(
                target = state.target,
                onDismiss = { onCloseDialog() },
                onConfirm = { server ->
                    viewModel.saveSmbServer(
                        server = server,
                        ownerElevated = profileUiState.canModifyOwnerProtected,
                    )
                    onCloseDialog()
                },
                canShareWithOthers = state.canShareWithOthers,
                ownerProfileId = state.ownerProfileId,
            )
        }

        is SettingDialogState.OwnerGuard -> {
            val owner = profileUiState.ownerProfile
            if (owner == null) {
                onCloseDialog()
            } else {
                OwnerGuardDialog(
                    ownerProfile = owner,
                    avatarFile = profileAvatarFiles[owner.id],
                    cooldownRemainingSec = profileUiState.pinCooldownRemainingSec,
                    onVerifyOwnerPin = { rawPin ->
                        profileViewModel.verifyOwnerPinForElevation(rawPin)
                    },
                    onOwnerPinVerified = {
                        val beforeDialog = controller.activeDialog
                        state.onAuthorized()
                        if (controller.activeDialog === beforeDialog) {
                            onCloseDialog()
                        }
                    },
                    onSwitchToOwner = {
                        onCloseDialog()
                        profileViewModel.switchProfile(owner.id)
                    },
                    onDismiss = { onCloseDialog() },
                )
            }
        }

        SettingDialogState.AddProfile -> {
            ProfileEditDialog(
                existingProfile = null,
                canTransferOwnership = false,
                pinCooldownRemainingSec = profileUiState.pinCooldownRemainingSec,
                onCreated = { name, avatar, rawPin, switchAndLinkNow ->
                    onCloseDialog()
                    profileViewModel.createProfile(
                        name = name,
                        avatar = avatar,
                        rawPin = rawPin,
                        onCreated = { created ->
                            if (switchAndLinkNow) {
                                onSwitchAndLinkProfile(created.id)
                            }
                        },
                        onError = { err ->
                            showToast(err.message ?: context.getString(R.string.components_unknown_error))
                        },
                    )
                },
                onDismiss = { onCloseDialog() },
            )
        }

        is SettingDialogState.EditProfile -> {
            val latestTarget = profileUiState.profiles.find { it.id == state.target.id } ?: state.target
            ProfileEditDialog(
                existingProfile = latestTarget,
                avatarFile = profileAvatarFiles[latestTarget.id],
                canTransferOwnership = profileUiState.activeProfile.isOwner && !latestTarget.isOwner,
                onVerifyPin = { id, rawPin -> profileViewModel.verifyPin(id, rawPin) },
                pinCooldownRemainingSec = profileUiState.pinCooldownRemainingSec,
                onUpdated = { id, name, avatar, pinUpdate ->
                    onCloseDialog()
                    profileViewModel.updateProfile(
                        profileId = id,
                        name = name,
                        avatar = avatar,
                        pinUpdate = pinUpdate,
                        onError = { err ->
                            showToast(err.message ?: context.getString(R.string.components_unknown_error))
                        },
                    )
                },
                onDelete = { id ->
                    if (!profileUiState.canModifyOwnerProtected) {
                        controller.activeDialog = SettingDialogState.OwnerGuard {
                            profileViewModel.deleteProfile(
                                profileId = id,
                                onError = { err ->
                                    showToast(err.message ?: context.getString(R.string.components_unknown_error))
                                },
                            )
                        }
                    } else {
                        onCloseDialog()
                        profileViewModel.deleteProfile(
                            profileId = id,
                            onError = { err ->
                                showToast(err.message ?: context.getString(R.string.components_unknown_error))
                            },
                        )
                    }
                },
                onTransferOwnership = { id ->
                    onCloseDialog()
                    profileViewModel.transferOwnership(
                        profileId = id,
                        onError = { err ->
                            showToast(err.message ?: context.getString(R.string.components_unknown_error))
                        },
                    )
                },
                onDismiss = { onCloseDialog() },
            )
        }

        is SettingDialogState.NoSignalStylePreview -> TifNoSignalStylePreviewOverlay(
            currentStyle = prefs.tifNoSignalStyle,
            currentAccentColor = prefs.tifNoSignalAccentColor,
            screensaverImageUris = screensaverImages,
            screensaverIntervalSeconds = 5,
            screensaverTransition = screensaverTransition,
            onSelect = {
                viewModel.updateTifNoSignalStyle(it.name)
                onCloseDialog()
            },
            onSelectAccentColor = {
                viewModel.updateTifNoSignalAccentColor(it.name)
            },
            onDismiss = { onCloseDialog() },
        )

        else -> {}
    }

    if (controller.showInternalImagePicker) {
        ScreensaverImagePicker(
            onDismiss = { controller.showInternalImagePicker = false; onCloseDialog() },
            onImport = { uris -> viewModel.importScreensaverImages(uris) },
        )
    }

    if (controller.showScreensaverGallery) {
        ScreensaverImageGallery(
            imageUris = screensaverImages,
            onDelete = { removed -> viewModel.deleteScreensaverImages(removed) },
            onDismiss = { controller.showScreensaverGallery = false; onCloseDialog() },
        )
    }

    if (controller.screensaverPreview || controller.screensaverPlayerPreview) {
        val isPlayerPreview = controller.screensaverPlayerPreview
        val upcoming = rememberUpcomingRecordings(
            enabled = screensaverShowUpcoming && !(isPlayerPreview && screensaverPlayerStyle == "PLAYER"),
            visible = true,
        )
        Dialog(
            onDismissRequest = {
                controller.screensaverPreview = false
                controller.screensaverPlayerPreview = false
                onCloseDialog()
            },
            properties = DialogProperties(usePlatformDefaultWidth = false),
        ) {
            Box(
                Modifier
                    .fillMaxSize()
                    .handleSettingBackKey {
                        controller.screensaverPreview = false
                        controller.screensaverPlayerPreview = false
                        onCloseDialog()
                    }
                    .clickable {
                        controller.screensaverPreview = false
                        controller.screensaverPlayerPreview = false
                        onCloseDialog()
                    },
            ) {
                if (isPlayerPreview && screensaverPlayerStyle == "PLAYER") {
                    PlayerScreensaverContent(
                        title = context.getString(R.string.setting_text_feb4b598e87e),
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color.Black),
                    )
                } else {
                    ScreensaverContent(
                        imageUris = screensaverImages,
                        intervalSeconds = 5,
                        transition = screensaverTransition,
                        upcomingRecordings = upcoming,
                    )
                }
            }
        }
    }
}
