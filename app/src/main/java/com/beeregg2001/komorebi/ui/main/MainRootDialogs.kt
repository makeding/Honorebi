@file:OptIn(ExperimentalComposeUiApi::class)

package com.beeregg2001.komorebi.ui.main
import com.beeregg2001.komorebi.R

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.speech.RecognizerIntent
import android.util.Log
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.RequiresApi
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.media3.common.util.UnstableApi
import com.beeregg2001.komorebi.common.UserFacingFailure
import com.beeregg2001.komorebi.common.safeRequestFocus
import com.beeregg2001.komorebi.ui.focus.awaitNextFrame
import com.beeregg2001.komorebi.data.mapper.ReserveMapper
import com.beeregg2001.komorebi.data.model.Channel
import com.beeregg2001.komorebi.data.model.ReserveItem
import com.beeregg2001.komorebi.data.model.ReserveRecordSettings
import com.beeregg2001.komorebi.ui.components.AiConciergePanel
import com.beeregg2001.komorebi.viewmodel.EpgUiState
import com.beeregg2001.komorebi.ui.epg.ProgramDetailMode
import com.beeregg2001.komorebi.ui.epg.ProgramDetailScreen
import com.beeregg2001.komorebi.ui.reserve.EpgReserveDialog
import com.beeregg2001.komorebi.ui.reserve.ReserveSettingsDialog
import com.beeregg2001.komorebi.ui.setting.SettingsCategory
import com.beeregg2001.komorebi.ui.setting.SettingsDestination
import com.beeregg2001.komorebi.ui.setting.SettingsFocusTarget
import com.beeregg2001.komorebi.ui.setting.SettingsScreen
import com.beeregg2001.komorebi.util.AudioRecorderHelper
import com.beeregg2001.komorebi.util.TitleNormalizer
import com.beeregg2001.komorebi.util.UpdateState
import com.beeregg2001.komorebi.viewmodel.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.OffsetDateTime
import androidx.lifecycle.compose.collectAsStateWithLifecycle

@UnstableApi
@RequiresApi(Build.VERSION_CODES.O)
@Composable
fun MainRootDialogs(
    state: MainRootState,
    channelViewModel: ChannelViewModel,
    epgViewModel: EpgViewModel,
    homeViewModel: HomeViewModel,
    recordViewModel: RecordViewModel,
    reserveViewModel: ReserveViewModel,
    aiConciergeViewModel: AiConciergeViewModel?,
    groupedChannels: Map<String, List<Channel>>,
    reserves: List<ReserveItem>,
    updateState: UpdateState,
    timeFormat: String,
    isSettingsInitialized: Boolean,
    isProfileGateLocked: Boolean = false,
    hasSyncError: Boolean,
    detailFocusRequester: FocusRequester,
    apiKey: String, // ★ 追加: 取得したAPIキーを受け取る
    onExitApp: () -> Unit,
    onCloseSettings: () -> Unit,
    closeAiConcierge: (Boolean) -> Unit,
    onGoToSettings: () -> Unit, // ★ 追加: 設定画面誘導コールバック
    onOpenWhatsNew: () -> Unit = {},
    onOpenProfilePicker: () -> Unit = {},
    onSwitchAndLinkProfile: (String) -> Unit = {},
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val isSingleReservationSubmitting by reserveViewModel.isSingleReservationSubmitting.collectAsStateWithLifecycle()
    val toruCounts by reserveViewModel.toruCounts.collectAsStateWithLifecycle()
    var editReservationFailure by remember(state.editingReserveItem?.id) { mutableStateOf<UserFacingFailure?>(null) }
    var newReservationFailure by remember(state.editingNewProgram?.id) { mutableStateOf<UserFacingFailure?>(null) }
    var deleteReservationFailure by remember(state.reserveToDelete?.id) { mutableStateOf<UserFacingFailure?>(null) }
    var epgDirectRecordFailure by remember { mutableStateOf<UserFacingFailure?>(null) }

    // ========================================================================
    // AIコンシェルジュ 音声入力ロジック
    // ========================================================================
    val aiTicketManager = state.aiTicketManager
    val isSpeechSupported = remember(state.isAiConciergeOpen) {
        state.isAiConciergeOpen &&
            context.packageManager.resolveActivity(
                Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH),
                0
            ) != null
    }

    val audioRecorderHelper = remember(context) {
        lazy { AudioRecorderHelper(context) }
    }
    var isRecordingVoice by remember { mutableStateOf(false) }

    DisposableEffect(audioRecorderHelper) {
        onDispose {
            if (audioRecorderHelper.isInitialized()) {
                audioRecorderHelper.value.release()
            }
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        if (!isGranted) {
            state.showToast(context.getString(R.string.components_mic_permission))
        }
    }

    val stopRecordingAndSend = {
        if (isRecordingVoice) {
            val file = if (audioRecorderHelper.isInitialized()) {
                audioRecorderHelper.value.stopRecording()
            } else {
                null
            }
            isRecordingVoice = false

            if (file != null && file.exists() && file.length() > 0) {
                Log.i("AI_Concierge", "🎙️ 録音完了、Geminiに送信します (${file.length()} bytes)")
                val audioBytes = file.readBytes()

                aiConciergeViewModel?.sendAudioWithContext(
                    audioBytes = audioBytes,
                    liveChannels = channelViewModel.groupedChannels.value,
                    recentRecordings = recordViewModel.recentRecordings.value,
                    groupedSeries = recordViewModel.groupedSeries.value,
                    activeReserves = reserveViewModel.reserves.value
                )
            } else {
                state.showToast(context.getString(R.string.components_voice_short))
            }
        }
    }

    // ========================================================================
    // ダイアログ & オーバーレイ UI
    // ========================================================================

    if (hasSyncError) {
        val errorMessage = recordViewModel.syncProgress.value.error ?: context.getString(R.string.components_unknown_error)
        SyncErrorDialog(
            errorMessage = errorMessage,
            onRetry = {
                recordViewModel.clearSyncError()
                recordViewModel.triggerSmartSync()
            },
            onDismiss = { recordViewModel.clearSyncError() }
        )
    }

    if (state.selectedProgramForAutoReserve != null) {
        val program = state.selectedProgramForAutoReserve!!
        val initialKeyword = TitleNormalizer.extractDisplayTitle(program.title)
        val now = OffsetDateTime.now()
        val start = runCatching { OffsetDateTime.parse(program.startTime) }.getOrDefault(now)
        val end =
            runCatching { OffsetDateTime.parse(program.endTime) }.getOrDefault(now.plusHours(1))

        EpgReserveDialog(
            initialKeyword = initialKeyword,
            initialStartTime = start,
            initialEndTime = end,
            onConfirm = { keyword, daysOfWeek, startH, startM, endH, endM, exc, tOnly, bType, fuzzy, dup, pri, relay, exact ->
                val channelId = program.channel?.id
                val matchedChannel = groupedChannels.values.flatten().find { it.id == channelId }

                if (matchedChannel?.capabilities?.recording == false) {
                    state.showToast(context.getString(R.string.components_nettv_no_recording))
                    return@EpgReserveDialog
                }

                val nId = matchedChannel?.networkId?.toInt() ?: 0
                val sId = matchedChannel?.serviceId?.toInt() ?: 0
                var tsId = matchedChannel?.transportStreamId?.toInt() ?: 0

                if (tsId == 0 && nId != 0 && sId != 0) {
                    val currentEpgState = epgViewModel.uiState
                    if (currentEpgState is EpgUiState.Success) {
                        val epgChannel = currentEpgState.data.find {
                            it.channel.id == channelId || (it.channel.network_id == nId && it.channel.service_id == sId)
                        }?.channel
                        if (epgChannel != null) {
                            tsId = epgChannel.transport_stream_id ?: 0
                        }
                    }
                }

                if (tsId == 0 && nId != 0 && sId != 0) {
                    val searchResults = epgViewModel.searchResults.value
                    val matchedSearch = searchResults.find {
                        it.channel.id == channelId || (it.channel.network_id == nId && it.channel.service_id == sId)
                    }
                    if (matchedSearch != null) {
                        tsId = matchedSearch.channel.transport_stream_id ?: 0
                    }
                }

                if (tsId == 0 && nId in 32736..32742) {
                    tsId = nId
                }

                reserveViewModel.addEpgReserve(
                    keyword = keyword, networkId = nId, transportStreamId = tsId, serviceId = sId,
                    daysOfWeek = daysOfWeek, startHour = startH, startMinute = startM,
                    endHour = endH, endMinute = endM, excludeKeyword = exc, isTitleOnly = tOnly,
                    broadcastType = bType, isFuzzySearch = fuzzy, duplicateScope = dup,
                    priority = pri, isEventRelay = relay, isExactRecord = exact,
                    onFailure = { state.showToast("${it.message} [${it.code}]") },
                    onSuccess = {
                        scope.launch {
                            state.selectedProgramForAutoReserve = null
                            delay(300)
                            state.showToast(context.getString(R.string.components_auto_record_created, keyword))
                        }
                    }
                )
            },
            onDismiss = { state.selectedProgramForAutoReserve = null },
            timeFormat = timeFormat
        )
    }

    if (state.selectedConditionReserveItem != null) {
        val program =
            remember(state.selectedConditionReserveItem) { ReserveMapper.toEpgProgram(state.selectedConditionReserveItem!!) }
        ProgramDetailScreen(
            program = program,
            mode = ProgramDetailMode.RESERVE,
            isReserved = true,
            isReadOnly = true,
            onBackClick = { state.selectedConditionReserveItem = null },
            initialFocusRequester = detailFocusRequester,
            timeFormat = timeFormat,
            toruCount = toruCounts[program.id],
        )
    }

    if (state.selectedReserve != null) {
        val program =
            remember(state.selectedReserve) { ReserveMapper.toEpgProgram(state.selectedReserve!!) }
        ProgramDetailScreen(
            program = program, mode = ProgramDetailMode.RESERVE, isReserved = true,
            onBackClick = { state.selectedReserve = null },
            onDeleteReserveClick = { _ -> state.reserveToDelete = state.selectedReserve },
            onEditReserveClick = { _ ->
                reserveViewModel.refreshReserveItem(state.selectedReserve!!.id) { latest ->
                    state.editingReserveItem = latest ?: state.selectedReserve
                }
            },
            initialFocusRequester = detailFocusRequester, timeFormat = timeFormat,
            toruCount = toruCounts[program.id],
        )
    }

    if (state.epgSelectedProgram != null) {
        LaunchedEffect(state.epgSelectedProgram!!.id) { epgDirectRecordFailure = null }
        val relatedReserve = reserves.find { it.program.id == state.epgSelectedProgram!!.id }
        ProgramDetailScreen(
            program = state.epgSelectedProgram!!,
            mode = ProgramDetailMode.EPG,
            isReserved = relatedReserve != null,
            recordFailure = epgDirectRecordFailure,
            isRecordSubmitting = isSingleReservationSubmitting,
            onPlayClick = {
                val channel = groupedChannels.values.flatten().find { ch -> ch.id == it.channel_id }
                if (channel != null) {
                    state.playbackState.enterLive(channel)
                    homeViewModel.saveLastChannel(channel)
                    state.epgSelectedProgram = null
                }
            },
            onRecordClick = { program ->
                epgDirectRecordFailure = null
                if (program.source.equals("Jellyfin", ignoreCase = true)) {
                    state.showToast(context.getString(R.string.components_nettv_no_recording))
                    return@ProgramDetailScreen
                }
                reserveViewModel.addReserve(program.id) { result ->
                    if (state.epgSelectedProgram?.id != program.id) return@addReserve
                    when (result) {
                        SingleReservationResult.Success -> scope.launch {
                            state.epgSelectedProgram = null; delay(300)
                            state.showToast(context.getString(R.string.components_toast_reserved))
                        }
                        is SingleReservationResult.Failure ->
                            epgDirectRecordFailure = result.failure
                        SingleReservationResult.AlreadySubmitting -> Unit
                    }
                }
            },
            onEpgReserveClick = { program, keyword, daysOfWeek, startH, startM, endH, endM, exc, tOnly, bType, fuzzy, dup, pri, relay, exact ->
                val channel = groupedChannels.values.flatten().find { it.id == program.channel_id }
                if (channel?.capabilities?.recording == false || program.source.equals("Jellyfin", ignoreCase = true)) {
                    state.showToast(context.getString(R.string.components_nettv_no_recording))
                    return@ProgramDetailScreen
                }
                var finalTsId = channel?.transportStreamId?.toInt() ?: 0

                if (finalTsId == 0) {
                    val currentEpgState = epgViewModel.uiState
                    if (currentEpgState is EpgUiState.Success) {
                        val epgChannel = currentEpgState.data.find {
                            it.channel.id == program.channel_id || (it.channel.network_id == program.network_id && it.channel.service_id == program.service_id)
                        }?.channel
                        if (epgChannel != null) finalTsId = epgChannel.transport_stream_id ?: 0
                    }
                }

                if (finalTsId == 0) {
                    val searchResults = epgViewModel.searchResults.value
                    val matchedResult = searchResults.find {
                        it.program.id == program.id || it.channel.id == program.channel_id || (it.channel.network_id == program.network_id && it.channel.service_id == program.service_id)
                    }
                    if (matchedResult != null) finalTsId = matchedResult.channel.transport_stream_id ?: 0
                }

                if (finalTsId == 0 && program.network_id in 32736..32742) {
                    finalTsId = requireNotNull(program.network_id)
                }

                reserveViewModel.addEpgReserve(
                    keyword = keyword,
                    networkId = requireNotNull(program.network_id),
                    transportStreamId = finalTsId,
                    serviceId = requireNotNull(program.service_id),
                    daysOfWeek = daysOfWeek,
                    startHour = startH,
                    startMinute = startM,
                    endHour = endH,
                    endMinute = endM,
                    excludeKeyword = exc,
                    isTitleOnly = tOnly,
                    broadcastType = bType,
                    isFuzzySearch = fuzzy,
                    duplicateScope = dup,
                    priority = pri,
                    isEventRelay = relay,
                    isExactRecord = exact,
                    onFailure = { state.showToast("${it.message} [${it.code}]") },
                    onSuccess = {
                        scope.launch {
                            state.epgSelectedProgram = null; delay(300)
                            state.showToast(context.getString(R.string.components_epg_reservation_created))
                        }
                    }
                )
            },
            onRecordDetailClick = { program -> state.editingNewProgram = program },
            onEditReserveClick = { _ ->
                if (relatedReserve != null) reserveViewModel.refreshReserveItem(relatedReserve.id) {
                    state.editingReserveItem = it ?: relatedReserve
                }
            },
            onDeleteReserveClick = { _ ->
                if (relatedReserve != null) state.reserveToDelete = relatedReserve
            },
            onBackClick = { state.epgSelectedProgram = null },
            initialFocusRequester = detailFocusRequester,
            timeFormat = timeFormat,
            toruCount = toruCounts[state.epgSelectedProgram!!.id],
        )
    }

    if (state.editingReserveItem != null) {
        ReserveSettingsDialog(
            programTitle = state.editingReserveItem!!.program.title,
            initialSettings = state.editingReserveItem!!.recordSettings,
            isNewReservation = false,
            isSubmitting = isSingleReservationSubmitting,
            failure = editReservationFailure,
            onConfirm = { newSettings ->
                editReservationFailure = null
                reserveViewModel.updateReservation(state.editingReserveItem!!, newSettings) { result ->
                    when (result) {
                        SingleReservationResult.Success -> scope.launch {
                            state.editingReserveItem = null
                            state.showToast(context.getString(R.string.components_toast_reserve_updated))
                            awaitNextFrame(); detailFocusRequester.safeRequestFocus("ProgramDetail")
                        }
                        is SingleReservationResult.Failure -> editReservationFailure = result.failure
                        SingleReservationResult.AlreadySubmitting -> Unit
                    }
                }
            },
            onDismiss = {
                state.editingReserveItem = null
                scope.launch { awaitNextFrame(); detailFocusRequester.safeRequestFocus("ProgramDetail") }
            }
        )
    }

    if (state.editingNewProgram != null) {
        val defaultSettings = remember {
            ReserveRecordSettings(
                isEnabled = true,
                priority = 3,
                recordingMode = "SpecifiedService",
                isEventRelayFollowEnabled = true
            )
        }
        ReserveSettingsDialog(
            programTitle = state.editingNewProgram!!.title,
            initialSettings = defaultSettings,
            isNewReservation = true,
            isSubmitting = isSingleReservationSubmitting,
            failure = newReservationFailure,
            onConfirm = { newSettings ->
                newReservationFailure = null
                reserveViewModel.addReserveWithSettings(state.editingNewProgram!!.id, newSettings) { result ->
                    when (result) {
                        SingleReservationResult.Success -> scope.launch {
                            state.editingNewProgram = null; state.epgSelectedProgram = null
                            delay(300); state.showToast(context.getString(R.string.components_toast_reserved))
                        }
                        is SingleReservationResult.Failure -> newReservationFailure = result.failure
                        SingleReservationResult.AlreadySubmitting -> Unit
                    }
                }
            },
            onDismiss = {
                state.editingNewProgram = null
                scope.launch { awaitNextFrame(); detailFocusRequester.safeRequestFocus("ProgramDetail") }
            }
        )
    }

    if (state.reserveToDelete != null) {
        DeleteConfirmationDialog(
            title = context.getString(R.string.components_delete_reserve_title),
            message = context.getString(
                R.string.components_delete_reserve_message,
                state.reserveToDelete?.program?.title ?: ""
            ),
            isSubmitting = isSingleReservationSubmitting,
            failure = deleteReservationFailure,
            onConfirm = {
                val id = state.reserveToDelete!!.id
                deleteReservationFailure = null
                reserveViewModel.deleteReservation(id) { result ->
                    when (result) {
                        SingleReservationResult.Success -> scope.launch {
                            state.reserveToDelete = null
                            if (state.selectedReserve != null) state.selectedReserve = null
                            if (state.epgSelectedProgram != null) state.epgSelectedProgram = null
                            delay(300); state.showToast(context.getString(R.string.components_toast_reserve_deleted))
                        }
                        is SingleReservationResult.Failure -> deleteReservationFailure = result.failure
                        SingleReservationResult.AlreadySubmitting -> Unit
                    }
                }
            },
            onCancel = { state.reserveToDelete = null }
        )
    }

    val setupViewModel: SettingsViewModel = androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel()
    val accountRecoveryState by setupViewModel.accountRecoveryState.collectAsStateWithLifecycle()
    val expiredSessions by setupViewModel.expiredSessions.collectAsStateWithLifecycle(initialValue = false to false)
    val hasExpiredSession = expiredSessions.first || expiredSessions.second
    var initialQrOpen by remember { mutableStateOf(false) }
    LaunchedEffect(isSettingsInitialized, accountRecoveryState.isPending, state.isSettingsOpen, state.isSplashFinished) {
        if (!isSettingsInitialized && !accountRecoveryState.isPending && !state.isSettingsOpen && state.isSplashFinished) {
            initialQrOpen = true
        }
    }
    if (accountRecoveryState.isPending && !state.isSettingsOpen && state.isSplashFinished) {
        com.beeregg2001.komorebi.ui.setting.AccountRecoveryLandingDialog(
            state = accountRecoveryState,
            onImportPrevious = { setupViewModel.importSavedAccountAndSettings() },
            onStartFresh = { setupViewModel.startFreshFromAccountRecovery() },
        )
    } else if ((!isSettingsInitialized || initialQrOpen) && !state.isSettingsOpen && state.isSplashFinished &&
        state.playbackState.session.renderPlaybackTarget !is com.beeregg2001.komorebi.media.session.PlaybackTarget.LocalFile) {
        val setupState by setupViewModel.connectionSetupState.collectAsStateWithLifecycle()
        val setupIp by setupViewModel.localIpAddress.collectAsStateWithLifecycle()
        com.beeregg2001.komorebi.ui.setting.ConnectionSetupDialog(
            title = context.getString(R.string.components_initial_connection), serverIp = setupIp, state = setupState,
            onStart = { setupViewModel.startConnectionSetup() },
            onStop = { setupViewModel.stopGeminiLocalServer() },
            onDismiss = { if (isSettingsInitialized) initialQrOpen = false }, initialSetup = true,
            canFinishInitialSetup = isSettingsInitialized,
            onSelectTvInput = {
                setupViewModel.updateBackendType("TIF")
                initialQrOpen = false
                state.openSettings(SettingsDestination.Category(SettingsCategory.CONNECTION))
            },
            onManualInput = {
                initialQrOpen = false
                state.openSettings(SettingsDestination.Item(SettingsFocusTarget.CONNECTION_SETUP))
            },
        )
    }

    if (state.isSettingsOpen) {
        SettingsScreen(
            onBack = onCloseSettings,
            destination = state.settingsDestination,
            onOpenWhatsNew = onOpenWhatsNew,
            onOpenProfilePicker = onOpenProfilePicker,
            onSwitchAndLinkProfile = onSwitchAndLinkProfile,
            onClearLastChannel = {
                homeViewModel.clearLastChannelHistory()
                state.showToast(context.getString(R.string.components_channel_history_deleted))
            },
            onClearWatchHistory = { includeCloud ->
                recordViewModel.clearWatchHistory(includeCloud = includeCloud) { result ->
                    if (result.isSuccess) {
                        state.showToast(
                            if (includeCloud) context.getString(R.string.components_history_deleted_all)
                            else context.getString(R.string.components_history_deleted_local)
                        )
                    } else {
                        state.showToast(context.getString(R.string.components_history_delete_cloud_failed))
                    }
                }
            }
        )
    }

    val hasActiveSessionPromptBlocker = state.isSettingsOpen ||
        isProfileGateLocked ||
        state.isProfilePickerOpen ||
        state.showConnectionErrorDialog ||
        state.isOfflineMode ||
        state.playbackState.isPlaybackActive ||
        hasSyncError ||
        updateState is UpdateState.UpdateAvailable ||
        state.epgSelectedProgram != null ||
        state.selectedReserve != null ||
        state.selectedConditionReserveItem != null ||
        state.selectedProgramForAutoReserve != null ||
        state.editingReserveItem != null ||
        state.editingNewProgram != null ||
        state.reserveToDelete != null ||
        state.isAiConciergeOpen ||
        state.showAiKeyboardInput

    if (hasExpiredSession &&
        state.isSplashFinished &&
        isSettingsInitialized &&
        !accountRecoveryState.isPending &&
        !hasActiveSessionPromptBlocker
    ) {
        SessionExpiredDialog(setupViewModel)
    }

    if (updateState is UpdateState.UpdateAvailable &&
        !isProfileGateLocked &&
        !state.isProfilePickerOpen
    ) {
        val available = updateState
        RobustUpdateDialog(
            versionName = available.versionName, releaseNotes = available.releaseNotes,
            onConfirm = { homeViewModel.startUpdateDownload(available.apkUrl) },
            onDismiss = { homeViewModel.dismissUpdate() }
        )
    }

    val honoLinkInstallState by homeViewModel.honoLinkInstallState.collectAsStateWithLifecycle()
    val showAppUpdateBanner = updateState is UpdateState.Downloading || updateState is UpdateState.ReadyToInstall ||
        updateState is UpdateState.Installing || updateState is UpdateState.AwaitingInstallConfirmation
    if (showAppUpdateBanner) {
        Box(modifier = Modifier.fillMaxSize()) {
            UpdateProgressBanner(
                updateState = updateState,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(48.dp)
            )
        }
    } else if (honoLinkInstallState is moe.huggy.honorebi.data.honolink.HonoLinkInstallState.Resolving ||
        honoLinkInstallState is moe.huggy.honorebi.data.honolink.HonoLinkInstallState.Downloading ||
        honoLinkInstallState is moe.huggy.honorebi.data.honolink.HonoLinkInstallState.Preparing ||
        honoLinkInstallState is moe.huggy.honorebi.data.honolink.HonoLinkInstallState.AwaitingConfirmation ||
        honoLinkInstallState is moe.huggy.honorebi.data.honolink.HonoLinkInstallState.Installing
    ) {
        val state = honoLinkInstallState
        val isReady = state is moe.huggy.honorebi.data.honolink.HonoLinkInstallState.Preparing ||
            state is moe.huggy.honorebi.data.honolink.HonoLinkInstallState.AwaitingConfirmation ||
            state is moe.huggy.honorebi.data.honolink.HonoLinkInstallState.Installing
        val progress = (state as? moe.huggy.honorebi.data.honolink.HonoLinkInstallState.Downloading)?.progress
        val title = when (state) {
            is moe.huggy.honorebi.data.honolink.HonoLinkInstallState.Downloading ->
                if (state.version.isNotBlank()) "HonoLink ${state.version}" else "HonoLink"
            moe.huggy.honorebi.data.honolink.HonoLinkInstallState.Resolving ->
                stringResource(R.string.honolink_plugin_resolving)
            moe.huggy.honorebi.data.honolink.HonoLinkInstallState.Preparing ->
                stringResource(R.string.components_opening_installer)
            is moe.huggy.honorebi.data.honolink.HonoLinkInstallState.AwaitingConfirmation ->
                stringResource(R.string.components_confirming_install)
            else -> stringResource(R.string.components_installing)
        }
        Box(modifier = Modifier.fillMaxSize()) {
            UpdateProgressBanner(
                title = title,
                progress = progress,
                isReady = isReady,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(48.dp)
            )
        }
    }

    if (aiConciergeViewModel != null) {
        AiConciergePanel(
            isOpen = state.isAiConciergeOpen,
            chatHistory = aiConciergeViewModel.chatHistory.collectAsStateWithLifecycle().value,
            isSpeechSupported = isSpeechSupported,
            isRecording = isRecordingVoice,
            ticketManager = aiTicketManager,
            apiKey = apiKey, // ★ 追加: 取得したAPIキーを渡す
            onGoToSettings = onGoToSettings, // ★ 追加: 設定への誘導処理
            onClose = { closeAiConcierge(true) },
            onMicLongPressStart = {
                if (ContextCompat.checkSelfPermission(
                        context,
                        Manifest.permission.RECORD_AUDIO
                    ) == PackageManager.PERMISSION_GRANTED
                ) {
                    audioRecorderHelper.value.startRecording()
                    isRecordingVoice = true
                } else {
                    permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                }
            },
            onMicLongPressEnd = { stopRecordingAndSend() },
            onKeyboardClick = { state.showAiKeyboardInput = true }
        )
    }

    if (state.showAiKeyboardInput && aiConciergeViewModel != null) {
        AiTextInputDialog(
            onSubmit = { text ->
                state.showAiKeyboardInput = false
                scope.launch { delay(150); aiTicketManager.issue(AiFocusTicket.PANEL_DEFAULT) } // 必要に応じてパッケージ調整
                if (text.isNotBlank()) {
                    aiConciergeViewModel.sendTextWithContext(
                        userInput = text,
                        liveChannels = channelViewModel.groupedChannels.value,
                        recentRecordings = recordViewModel.recentRecordings.value,
                        groupedSeries = recordViewModel.groupedSeries.value,
                        activeReserves = reserveViewModel.reserves.value
                    )
                }
            },
            onDismiss = {
                state.showAiKeyboardInput = false
                scope.launch { delay(150); aiTicketManager.issue(AiFocusTicket.PANEL_DEFAULT) }
            }
        )
    }
}
