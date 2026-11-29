@file:OptIn(UnstableApi::class, ExperimentalAnimationApi::class, ExperimentalComposeUiApi::class)

package com.beeregg2001.komorebi.ui.live

import com.beeregg2001.komorebi.ui.player.PlaybackLoadingNotice

import android.graphics.Bitmap
import android.os.Build
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
import android.view.SurfaceView
import androidx.annotation.OptIn
import androidx.annotation.RequiresApi
import androidx.compose.animation.*
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import com.beeregg2001.komorebi.ui.player.rememberHlgToneMappingContent
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.focus.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.*
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.*
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.beeregg2001.komorebi.media.SystemMediaSession
import androidx.tv.material3.*
import com.beeregg2001.komorebi.common.AppStrings
import com.beeregg2001.komorebi.data.SettingsRepository
import com.beeregg2001.komorebi.viewmodel.*
import com.beeregg2001.komorebi.common.safeRequestFocus
import com.beeregg2001.komorebi.common.safeRequestFocusWithRetry
import com.beeregg2001.komorebi.data.model.AudioMode
import com.beeregg2001.komorebi.data.model.Channel
import com.beeregg2001.komorebi.data.model.RecordedProgram
import com.beeregg2001.komorebi.data.model.StreamQuality
import com.beeregg2001.komorebi.data.model.StreamSource
import com.beeregg2001.komorebi.ui.subtitle.NativeCaptionCue
import com.beeregg2001.komorebi.ui.subtitle.NativeCaptionOverlay
import com.beeregg2001.komorebi.ui.subtitle.rememberNativeCaptionCue
import com.beeregg2001.komorebi.ui.player.PlayerCropMode
import com.beeregg2001.komorebi.ui.player.PlayerSurface
import com.beeregg2001.komorebi.ui.player.PreparedPlayerPanel
import com.beeregg2001.komorebi.ui.player.PlayerZoomOrigin
import com.beeregg2001.komorebi.ui.player.B60MediaPlane
import com.beeregg2001.komorebi.ui.player.B60_INITIAL_MEDIA_PLANE
import com.beeregg2001.komorebi.ui.player.DataBroadcastingColorKey
import com.beeregg2001.komorebi.data.DataBroadcastingVirtualRemoteMode
import com.beeregg2001.komorebi.ui.player.B24DataBroadcastingWebViewOverlay
import com.beeregg2001.komorebi.ui.player.DataBroadcastingVirtualRemoteBarOverlay
import com.beeregg2001.komorebi.ui.player.DataBroadcastingRemoteCommand
import com.beeregg2001.komorebi.ui.player.B60InputSource
import com.beeregg2001.komorebi.ui.player.DataBroadcastingWebViewOverlay
import com.beeregg2001.komorebi.ui.player.DanmakuEngineMode
import com.beeregg2001.komorebi.ui.player.DanmakuOverlay
import com.beeregg2001.komorebi.ui.player.DanmakuViewHandle
import com.beeregg2001.komorebi.ui.player.PLAYER_CONTROLS_AUTO_HIDE_MS
import com.beeregg2001.komorebi.ui.player.PlayerOverlayEdgePaddingHorizontal
import com.beeregg2001.komorebi.ui.player.b60MediaPlane
import com.beeregg2001.komorebi.ui.player.rememberDataBroadcastingInputState
import com.beeregg2001.komorebi.ui.player.isDataBroadcastingToggleKeyEvent
import com.beeregg2001.komorebi.ui.theme.KomorebiTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.launch
import kotlinx.coroutines.Job
import org.json.JSONObject

private const val TAG = "LivePlayerScreen"
@RequiresApi(Build.VERSION_CODES.O)
@Composable
fun LivePlayerScreen(
    channel: Channel,
    initialQuality: String = "1080p-60fps",
    isNetworkAvailable: Boolean,
    isMiniListOpen: Boolean,
    onMiniListToggle: (Boolean) -> Unit,
    showOverlay: Boolean,
    onShowOverlayChange: (Boolean) -> Unit,
    isManualOverlay: Boolean,
    onManualOverlayChange: (Boolean) -> Unit,
    isPinnedOverlay: Boolean,
    onPinnedOverlayChange: (Boolean) -> Unit,
    isSubMenuOpen: Boolean,
    onSubMenuToggle: (Boolean) -> Unit,
    onChannelSelect: (Channel) -> Unit,
    onChannelPlaybackCommitted: (Channel) -> Unit = {},
    onChasePlaybackSelect: (RecordedProgram) -> Unit = {},
    onBackPressed: () -> Unit,
    onCheckDeviceCapabilities: () -> Unit = {},
    onShowToast: (String) -> Unit,
    isPiPMode: Boolean = false,
    onPiPRequested: () -> Unit = {},
    channelViewModel: ChannelViewModel,
    reserveViewModel: ReserveViewModel,
    recordViewModel: RecordViewModel,
    settingsViewModel: SettingsViewModel,
    livePlayerViewModel: LivePlayerViewModel,
    timeFormat: String = "24H",
    isDataBroadcastingMode: Boolean = false,
    onDataBroadcastingBack: () -> Unit = {},
    onDataBroadcastingColorKey: (DataBroadcastingColorKey) -> Unit = {}
) {
    val uiContext = LocalContext.current
    val colors = KomorebiTheme.colors
    val scope = rememberCoroutineScope()

    val ps = rememberLivePlayerState(uiContext)
    var isScreenOff by remember { mutableStateOf(false) }
    val isDeviceInteractive = com.beeregg2001.komorebi.media.LocalDeviceInteractive.current
    val powerManager = remember(uiContext) { uiContext.getSystemService(PowerManager::class.java) }
    val lifecycleOwner = LocalLifecycleOwner.current
    val currentKeepPlayingInBackground by rememberUpdatedState(
        com.beeregg2001.komorebi.media.LocalBackgroundAudioPlaybackEnabled.current
    )
    var hasStoppedByLifecycle by remember { mutableStateOf(false) }
    var isPausedAfterStandby by remember { mutableStateOf(false) }
    var standbyStartedElapsedMs by remember { mutableStateOf<Long?>(null) }
    var mainPlayerView by remember { mutableStateOf<PlayerView?>(null) }
    var standbySnapshot by remember { mutableStateOf<Bitmap?>(null) }
    var standbySnapshotGeneration by remember { mutableIntStateOf(0) }
    val channelBrowserOpenTrace = remember { ChannelBrowserOpenTrace() }

    val groupedChannels by channelViewModel.groupedChannels.collectAsState()
    val lastWatchedChannels by channelViewModel.lastWatchedChannels.collectAsState()
    val channelNavigation = remember(channel, groupedChannels, lastWatchedChannels) {
        deriveLiveChannelNavigation(channel, groupedChannels, lastWatchedChannels)
    }
    val displayFlatChannels = channelNavigation.flatChannels
    val displayLastWatchedChannels = channelNavigation.recentChannels
    val currentChannelItem = channelNavigation.currentChannel
    val hasTifSource = usesLiveOsd(currentChannelItem.id, currentChannelItem.type)
    var isTifChannel by remember(currentChannelItem.id) { mutableStateOf(hasTifSource) }

    val playerClockMode by settingsViewModel.playerClockMode.collectAsState()
    val dataBroadcastingSettings by settingsViewModel.dataBroadcastingSettings.collectAsState()
    val mirakurunIp by settingsViewModel.mirakurunIp.collectAsState()
    val mirakurunPort by settingsViewModel.mirakurunPort.collectAsState()
    val edcbIp by settingsViewModel.edcbIp.collectAsState()
    val edcbPort by settingsViewModel.edcbPort.collectAsState()
    val backendType by settingsViewModel.backendType.collectAsState()
    val konomiIp by settingsViewModel.konomiIp.collectAsState()
    val konomiPort by settingsViewModel.konomiPort.collectAsState()

    val availableSources by livePlayerViewModel.availableSources.collectAsState()
    val currentLogoUrl by livePlayerViewModel.currentLogoUrl.collectAsState()
    val channelLogoUrls by channelViewModel.channelLogoUrls.collectAsState()
    val shouldCropLogo by livePlayerViewModel.shouldCropLogo.collectAsState()
    val mainBackendType by livePlayerViewModel.mainBackendType.collectAsState()
    val sharedCurrentLogoUrl = remember(channelLogoUrls, currentChannelItem, currentLogoUrl) {
        channelLogoUrls.logoUrlFor(currentChannelItem).ifBlank { currentLogoUrl }
    }

    val commentSpeedStr by settingsViewModel.commentSpeed.collectAsState()
    val commentFontSizeStr by settingsViewModel.commentFontSize.collectAsState()
    val commentOpacityStr by settingsViewModel.commentOpacity.collectAsState()
    val commentMaxLinesStr by settingsViewModel.commentMaxLines.collectAsState()
    val commentDefaultDisplayStr by settingsViewModel.commentDefaultDisplay.collectAsState()
    val commentEngineStr by settingsViewModel.commentEngine.collectAsState()
    val audioOutputMode by settingsViewModel.audioOutputMode.collectAsState()
    val hdrRenderMode by livePlayerViewModel.hdrRenderMode.collectAsState()
    val isHdrToSdrToneMappingSupported = remember(livePlayerViewModel) {
        livePlayerViewModel.isHdrToSdrToneMappingSupported
    }
    val liveSubtitleDefaultStr by settingsViewModel.liveSubtitleDefault.collectAsState()
    val allowMirakurunDual by settingsViewModel.labAllowMirakurunDual.collectAsState()

    val commentSpeed = commentSpeedStr.toFloatOrNull() ?: 1.0f
    val commentFontSizeScale = commentFontSizeStr.toFloatOrNull() ?: 1.0f
    val commentOpacity = commentOpacityStr.toFloatOrNull() ?: 1.0f
    val commentMaxLines = commentMaxLinesStr.toIntOrNull() ?: 0
    val commentEngine = remember(commentEngineStr) { DanmakuEngineMode.fromId(commentEngineStr) }

    var isCommentEnabled by rememberSaveable(commentDefaultDisplayStr) {
        mutableStateOf(commentDefaultDisplayStr == "ON")
    }
    val subtitleEnabledState =
        rememberSaveable(liveSubtitleDefaultStr) { mutableStateOf(liveSubtitleDefaultStr == "ON") }
    val isSubtitleEnabled by subtitleEnabledState
    var isMiniPlayerSelectionPending by rememberSaveable { mutableStateOf(false) }

    val reserves by reserveViewModel.reserves.collectAsState()
    val recentRecordings by recordViewModel.recentRecordings.collectAsState()
    val activeReserve = remember(reserves, currentChannelItem.programPresent?.id) {
        reserves.find { it.program.id == currentChannelItem.programPresent?.id }
    }
    val currentRecordingProgram = remember(currentChannelItem, recentRecordings) {
        recordViewModel.findCurrentRecordingForChannel(currentChannelItem, recentRecordings)
    }
    val isRecording = activeReserve != null || currentRecordingProgram != null
    var isChasePlaybackResolving by remember { mutableStateOf(false) }
    var chasePlaybackMessage by remember { mutableStateOf<String?>(null) }
    val chasePlaybackFence = remember { ChasePlaybackRequestFence() }
    var chaseLookupJob by remember { mutableStateOf<Job?>(null) }
    var recordActionMessage by remember { mutableStateOf<String?>(null) }
    var recordActionGeneration by remember { mutableIntStateOf(0) }
    var isRecordActionPending by remember { mutableStateOf(false) }
    val latestCurrentChannelId by rememberUpdatedState(currentChannelItem.id)
    val isRecordActionSubmitting by reserveViewModel.isSingleReservationSubmitting.collectAsState()

    val currentIsManualOverlay by rememberUpdatedState(isManualOverlay)
    val currentIsPinnedOverlay by rememberUpdatedState(isPinnedOverlay)
    val currentIsSubMenuOpen by rememberUpdatedState(isSubMenuOpen)
    val currentIsMiniListOpen by rememberUpdatedState(isMiniListOpen)

    var isHeavyUiReady by remember { mutableStateOf(false) }
    val isEmulator =
        remember { Build.FINGERPRINT.startsWith("generic") || Build.MODEL.contains("google_sdk") || Build.PRODUCT == "google_sdk" }

    val danmakuViewRef = remember { mutableStateOf<DanmakuViewHandle?>(null) }
    val mainPlayer by livePlayerViewModel.mainPlayer.collectAsState()
    val dualPlayer by livePlayerViewModel.dualPlayer.collectAsState()
    val mainRuntimeState by livePlayerViewModel.mainRuntimeState.collectAsState()
    val isHlgContent = rememberHlgToneMappingContent(mainRuntimeState.tracks, currentChannelItem.id)
    val dualRuntimeState by livePlayerViewModel.dualRuntimeState.collectAsState()
    val isMainPlaying = mainRuntimeState.isPlaying
    val isDualPlaying = dualRuntimeState.isPlaying
    com.beeregg2001.komorebi.ui.screensaver.TrackPlayerIdle(
        mainPlayer, currentChannelItem.programPresent?.title.orEmpty(), currentChannelItem.name,
    )
    com.beeregg2001.komorebi.ui.screensaver.TrackPlayerIdle(
        dualPlayer, ps.dualRightChannel?.programPresent?.title.orEmpty(), ps.dualRightChannel?.name.orEmpty(),
    )
    val mainSessionToken by livePlayerViewModel.mainSessionToken.collectAsState()
    val dualSessionToken by livePlayerViewModel.dualSessionToken.collectAsState()
    val mainSubtitleLanguages by livePlayerViewModel.mainSubtitleLanguages.collectAsState()
    val dualSubtitleLanguages by livePlayerViewModel.dualSubtitleLanguages.collectAsState()
    val currentSubtitleLanguageId by livePlayerViewModel.currentSubtitleLanguageId.collectAsState()

    val previousChannel = channelNavigation.previousChannel
    val nextChannel = channelNavigation.nextChannel
    val activeSubtitleLanguages = if (ps.isDualDisplayMode && ps.activeDualPlayerIndex == 1) {
        dualSubtitleLanguages
    } else {
        mainSubtitleLanguages
    }
    val mainCaptionEvents = remember(livePlayerViewModel) {
        livePlayerViewModel.mainSubtitleEvents.filter {
            it.type == NativeCaptionCue.TYPE_CAPTION
        }
    }
    val mainSuperimposeEvents = remember(livePlayerViewModel) {
        livePlayerViewModel.mainSubtitleEvents.filter {
            it.type == NativeCaptionCue.TYPE_SUPERIMPOSE
        }
    }
    val dualCaptionEvents = remember(livePlayerViewModel) {
        livePlayerViewModel.dualSubtitleEvents.filter {
            it.type == NativeCaptionCue.TYPE_CAPTION
        }
    }
    val dualSuperimposeEvents = remember(livePlayerViewModel) {
        livePlayerViewModel.dualSubtitleEvents.filter {
            it.type == NativeCaptionCue.TYPE_SUPERIMPOSE
        }
    }
    val mainCaptionCue = rememberNativeCaptionCue(
        events = mainCaptionEvents,
        enabled = isSubtitleEnabled,
        resetKey = mainSessionToken to currentSubtitleLanguageId,
        clockRunning = isMainPlaying,
        positionMsProvider = { mainPlayer?.currentPosition ?: 0L }
    )
    val dualCaptionCue = rememberNativeCaptionCue(
        events = dualCaptionEvents,
        enabled = ps.isDualDisplayMode && isSubtitleEnabled,
        resetKey = dualSessionToken to currentSubtitleLanguageId,
        clockRunning = isDualPlaying,
        positionMsProvider = { dualPlayer?.currentPosition ?: 0L }
    )
    val mainSuperimposeCue = rememberNativeCaptionCue(
        events = mainSuperimposeEvents,
        enabled = true,
        resetKey = mainSessionToken,
        clockRunning = isMainPlaying,
        positionMsProvider = { mainPlayer?.currentPosition ?: 0L }
    )
    val dualSuperimposeCue = rememberNativeCaptionCue(
        events = dualSuperimposeEvents,
        enabled = ps.isDualDisplayMode,
        resetKey = dualSessionToken,
        clockRunning = isDualPlaying,
        positionMsProvider = { dualPlayer?.currentPosition ?: 0L }
    )

    val mainFocusRequester = remember { FocusRequester() }
    val listFocusRequester = remember { FocusRequester() }
    val subMenuFocusRequester = remember { FocusRequester() }
    val scrollState = rememberScrollState()
    var localDataBroadcastingMode by rememberSaveable(currentChannelItem.id) {
        mutableStateOf(false)
    }
    val dataBroadcastingInput = rememberDataBroadcastingInputState(currentChannelItem.id)
    var dataBroadcastingRemoteSequence by rememberSaveable { mutableLongStateOf(0L) }
    var dataBroadcastingRemoteCommand by remember { mutableStateOf<DataBroadcastingRemoteCommand?>(null) }
    var dataBroadcastingMediaPlane by remember(currentChannelItem.id) {
        mutableStateOf<B60MediaPlane?>(null)
    }
    var isB60CaptionSubscribed by remember(currentChannelItem.id) {
        mutableStateOf(false)
    }
    var isDataBroadcastingBlank by rememberSaveable(currentChannelItem.id) {
        mutableStateOf(false)
    }
    var hasShownDataBroadcastingHint by rememberSaveable { mutableStateOf(false) }

    val mainError by livePlayerViewModel.mainPlayerError.collectAsState()
    val mainErrorIsCapabilityRelated by livePlayerViewModel.mainPlayerErrorIsCapabilityRelated.collectAsState()

    LaunchedEffect(livePlayerViewModel) {
        livePlayerViewModel.playbackNotices.collect(onShowToast)
    }
    val mainStatus by livePlayerViewModel.mainSseStatus.collectAsState()
    val mainDetail by livePlayerViewModel.mainSseDetail.collectAsState()
    val dualStatus by livePlayerViewModel.dualSseStatus.collectAsState()
    val dualDetail by livePlayerViewModel.dualSseDetail.collectAsState()

    val availableQualities by livePlayerViewModel.availableQualities.collectAsState(initial = StreamQuality.DEFAULT_QUALITIES)
    val currentRawMmtsQualities by livePlayerViewModel.mainRawMmtsQualities.collectAsState()
    val isQualitiesLoaded by livePlayerViewModel.isQualitiesLoaded.collectAsState()
    val effectiveAvailableQualities = remember(availableQualities, currentChannelItem, currentRawMmtsQualities, ps.currentStreamSource) {
        effectiveLiveQualities(availableQualities, currentChannelItem, currentRawMmtsQualities, ps.currentStreamSource)
    }
    val streamRestartQualityKey = if (ps.currentQuality.isRawMmts) {
        StreamQuality.RAW_MMTS_PRIMARY_VALUE
    } else {
        ps.currentQuality.value
    }

    LaunchedEffect(currentChannelItem.id, effectiveAvailableQualities) {
        if (ps.currentQuality.isRawMmts &&
            effectiveAvailableQualities.none { it.value == ps.currentQuality.value }) {
            val automatic = effectiveAvailableQualities.firstOrNull()
                ?: StreamQuality.rawMmtsQualities(currentChannelItem).first()
            if (livePlayerViewModel.switchRawMmtsLayer(
                    automatic, ps.currentAudioMode == AudioMode.MAIN)) {
                ps.currentQuality = automatic
                onShowToast("選択した放送画質がなくなったため、自動に戻しました")
            }
        }
    }

    val currentLiveQualityStr by settingsViewModel.liveQuality.collectAsState()
    val dualQuality = ps.dualRightChannel?.let {
        liveSlotQuality(availableQualities, it, currentLiveQualityStr, ps.currentStreamSource)
    }
    val dualQualityKey = dualQuality?.let {
        if (it.isRawMmts) StreamQuality.RAW_MMTS_PRIMARY_VALUE else it.value
    }
    val isB60Channel = currentChannelItem.type.equals("BS4K", ignoreCase = true)
    val isB24Channel = !isB60Channel &&
        ps.currentStreamSource == StreamSource.KONOMITV &&
        konomiIp.isNotBlank() &&
        currentChannelItem.serviceId != null &&
        !currentChannelItem.isJellyfin &&
        !currentChannelItem.id.startsWith("tif:") &&
        (currentChannelItem.capabilities.dataBroadcasting ||
            currentChannelItem.type in setOf("GR", "BS", "CS", "SKY"))
    val isDataBroadcastingSupported = isB60Channel || isB24Channel
    val isDataBroadcastingActive = isDataBroadcastingSupported &&
        (isDataBroadcastingMode || localDataBroadcastingMode)
    val konomiBaseUrl = remember(konomiIp, konomiPort) {
        if (konomiIp.isBlank()) "" else com.beeregg2001.komorebi.common.UrlBuilder.formatBaseUrl(konomiIp, konomiPort, "https")
    }
    val b24ApiQuality = remember(availableQualities, currentChannelItem.id, currentLiveQualityStr, ps.currentStreamSource) {
        liveSlotQuality(availableQualities, currentChannelItem, currentLiveQualityStr, ps.currentStreamSource).value
    }
    var isB24PreloadReady by remember(currentChannelItem.id, b24ApiQuality) { mutableStateOf(false) }
    LaunchedEffect(
        currentChannelItem.id,
        b24ApiQuality,
        isB24Channel,
        dataBroadcastingSettings.preloadB24InBackground,
        mainRuntimeState.playbackState,
        isPiPMode,
        ps.isDualDisplayMode,
    ) {
        if (!isB24Channel ||
            !dataBroadcastingSettings.preloadB24InBackground ||
            isPiPMode ||
            ps.isDualDisplayMode
        ) {
            isB24PreloadReady = false
            return@LaunchedEffect
        }
        if (isB24PreloadReady) return@LaunchedEffect
        if (mainRuntimeState.playbackState == Player.STATE_READY) {
            delay(5_000L)
            isB24PreloadReady = true
        }
    }
    val dispatchDataBroadcastingRemoteKey: (String) -> Unit = { key ->
        dataBroadcastingRemoteSequence += 1L
        dataBroadcastingRemoteCommand = DataBroadcastingRemoteCommand(
            id = dataBroadcastingRemoteSequence,
            key = key
        )
    }
    val dispatchDataBroadcastingBack: () -> Unit = {
        onDataBroadcastingBack()
        dispatchDataBroadcastingRemoteKey("back")
    }
    val exitLocalDataBroadcasting: () -> Unit = {
        localDataBroadcastingMode = false
        isDataBroadcastingBlank = false
        dataBroadcastingRemoteCommand = null
        dataBroadcastingMediaPlane = null
        dataBroadcastingInput.reset()
    }
    val dispatchDataBroadcastingColorKey: (DataBroadcastingColorKey) -> Unit = { colorKey ->
        onDataBroadcastingColorKey(colorKey)
        dispatchDataBroadcastingRemoteKey(
            when (colorKey) {
                DataBroadcastingColorKey.Blue -> "blue"
                DataBroadcastingColorKey.Red -> "red"
                DataBroadcastingColorKey.Green -> "green"
                DataBroadcastingColorKey.Yellow -> "yellow"
            }
        )
    }
    val openLocalDataBroadcasting: () -> Unit = {
        if (!isDataBroadcastingActive && !isDataBroadcastingMode &&
            !ps.isDualDisplayMode && isDataBroadcastingSupported
        ) {
            localDataBroadcastingMode = true
            isDataBroadcastingBlank = false
            dataBroadcastingInput.closeVirtualRemote()
            dataBroadcastingInput.onDataBroadcastingActivated(dataBroadcastingSettings.virtualRemoteMode)
            if (!hasShownDataBroadcastingHint) {
                hasShownDataBroadcastingHint = true
                onShowToast(
                    "戻るを長押しで仮想リモコンバー、戻る2回でテレビ画面"
                )
            }
        }
    }

    LaunchedEffect(mainError, mainStatus, mainDetail) {
        ps.playerError = mainError
        ps.sseStatus = mainStatus
        ps.sseDetail = mainDetail
    }

    LaunchedEffect(dualStatus, dualDetail) {
        ps.dualSseStatus = dualStatus
        ps.dualSseDetail = dualDetail
    }

    var isSourceInitialized by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        if (!isSourceInitialized) {
            ps.currentStreamSource = livePlayerViewModel.getInitialStreamSource()
            ps.isEdcbDirect = livePlayerViewModel.getInitialEdcbDirect()
            isSourceInitialized = true
        }
    }

    LaunchedEffect(ps.currentStreamSource, ps.isEdcbDirect) {
        livePlayerViewModel.fetchAvailableQualities(ps.currentStreamSource, ps.isEdcbDirect)
    }

    var bs4kInitialQualityApplied by remember(currentChannelItem.id) { mutableStateOf(false) }
    LaunchedEffect(
        effectiveAvailableQualities,
        isQualitiesLoaded,
        currentLiveQualityStr,
        currentChannelItem.id
    ) {
        if (isQualitiesLoaded && effectiveAvailableQualities.isNotEmpty()) {
            val isBs4k = currentChannelItem.type.equals("BS4K", ignoreCase = true)
            val matched = when {
                isBs4k && !bs4kInitialQualityApplied -> effectiveAvailableQualities.firstOrNull { it.isRawMmts }
                isBs4k -> effectiveAvailableQualities.firstOrNull { it.value == ps.currentQuality.value }
                else -> effectiveAvailableQualities.find { it.value == currentLiveQualityStr }
            }
            if (matched != null) {
                ps.currentQuality = matched
            } else {
                val fallback = effectiveAvailableQualities.first()
                ps.currentQuality = fallback
                if (!fallback.isRawMmts && !currentChannelItem.supportsLiveStreamSession()) {
                    Log.w(
                        TAG,
                        "User's liveQuality ($currentLiveQualityStr) is not in the list. Falling back to default."
                    )
                    livePlayerViewModel.saveLiveQuality(fallback.value)
                }
            }
            if (isBs4k) bs4kInitialQualityApplied = true
        }
    }

    LaunchedEffect(isPiPMode) {
        if (isPiPMode) {
            if ((ps.currentStreamSource == StreamSource.MIRAKURUN || ps.currentStreamSource == StreamSource.EDCB) && allowMirakurunDual != "ON") {
                ps.previousStreamSource = ps.currentStreamSource
                if (availableSources.contains(StreamSource.KONOMITV)) {
                    ps.currentStreamSource = StreamSource.KONOMITV
                    onShowToast("負荷軽減のためKonomiTVソースに切り替えました")
                }
            }
        } else {
            if (!ps.isDualDisplayMode && ps.previousStreamSource != null) {
                if (availableSources.contains(ps.previousStreamSource!!)) {
                    ps.currentStreamSource = ps.previousStreamSource!!
                    onShowToast("元のストリーミングソースに復帰しました")
                }
                ps.previousStreamSource = null
            }
        }
    }

    val videoWidth = mainRuntimeState.videoSize.width
    val videoHeight = mainRuntimeState.videoSize.height
    val pixelWidthHeightRatio = mainRuntimeState.videoSize.pixelWidthHeightRatio
    val dualVideoWidth = dualRuntimeState.videoSize.width
    val dualVideoHeight = dualRuntimeState.videoSize.height
    val dualPixelWidthHeightRatio = dualRuntimeState.videoSize.pixelWidthHeightRatio
    val isMainBuffering = mainRuntimeState.playbackState == Player.STATE_BUFFERING
    val isDualBuffering = dualRuntimeState.playbackState == Player.STATE_BUFFERING
    val mainPlaybackState = mainRuntimeState.playbackState
    val hasMainRenderedFirstFrame = mainRuntimeState.renderedFrameGeneration > 0
    var lastChannelIdForSwitchHint by remember { mutableStateOf(currentChannelItem.id) }
    var isChannelSwitchDebouncing by remember { mutableStateOf(false) }

    LaunchedEffect(currentChannelItem.id) {
        if (currentChannelItem.id == lastChannelIdForSwitchHint) return@LaunchedEffect
        lastChannelIdForSwitchHint = currentChannelItem.id
        isChannelSwitchDebouncing = true
        delay(LivePlayerViewModel.CHANNEL_SWITCH_STREAM_DEBOUNCE_MS)
        isChannelSwitchDebouncing = false
    }

    LaunchedEffect(isMainPlaying) { ps.isPlayerPlaying = isMainPlaying }

    SystemMediaSession(
        player = mainPlayer,
        title = currentChannelItem.programPresent?.title ?: currentChannelItem.name,
        subtitle = currentChannelItem.name,
        artworkUrl = sharedCurrentLogoUrl,
        mediaType = MediaMetadata.MEDIA_TYPE_TV_CHANNEL,
        isLoading = isLiveMediaSessionLoading(
            currentChannelId = currentChannelItem.id,
            lastChannelIdForSwitchHint = lastChannelIdForSwitchHint,
            hasRenderedFirstFrame = hasMainRenderedFirstFrame,
            isBuffering = isMainBuffering
        ),
        onPrevious = previousChannel?.let { target -> { onChannelSelect(target) } },
        onNext = nextChannel?.let { target -> { onChannelSelect(target) } },
        onStop = onBackPressed
    )

    DisposableEffect(Unit) {
        channelViewModel.setPollingPaused(true)
        onDispose {
            Log.d(
                TAG,
                "LivePlayerScreen disposed: channel=${currentChannelItem.displayChannelId}, " +
                    "releasing players to free hardware decoders."
            )
            livePlayerViewModel.releasePlayers("screen_dispose")
            channelViewModel.setPollingPaused(false)
        }
    }

    // The root has the single process-wide connectivity observer. Feed its current state
    // into the live slot gate so an offline media/SSE callback waits for an online edge.
    LaunchedEffect(isNetworkAvailable) {
        livePlayerViewModel.onDeviceNetworkChanged(isNetworkAvailable)
    }

    fun clearStandbySnapshot() {
        standbySnapshotGeneration++
        standbySnapshot?.let { if (!it.isRecycled) it.recycle() }
        standbySnapshot = null
    }

    fun stopLiveForLifecycle(reason: String, isStandby: Boolean = false) {
        if (isStandby && standbyStartedElapsedMs == null) {
            standbyStartedElapsedMs = SystemClock.elapsedRealtime()
        }
        if (!hasStoppedByLifecycle) {
            hasStoppedByLifecycle = true
            val surfaceView = if (isStandby && !isTifChannel && standbySnapshot == null) {
                findSurfaceView(mainPlayerView?.videoSurfaceView)
            } else {
                null
            }
            if (surfaceView != null && surfaceView.holder.surface?.isValid == true) {
                val captureGen = ++standbySnapshotGeneration
                mainPlayer?.playWhenReady = false
                captureSurfaceSnapshotForStandby(surfaceView) { captured ->
                    if (captured != null) {
                        if ((hasStoppedByLifecycle || isPausedAfterStandby) && standbySnapshotGeneration == captureGen) {
                            standbySnapshot?.let { if (!it.isRecycled) it.recycle() }
                            standbySnapshot = captured
                        } else if (!captured.isRecycled) {
                            captured.recycle()
                        }
                    }
                    if (hasStoppedByLifecycle) {
                        livePlayerViewModel.releasePlayers(reason)
                    }
                }
                return
            }
            livePlayerViewModel.releasePlayers(reason)
        } else if (!isStandby) {
            clearStandbySnapshot()
            livePlayerViewModel.releasePlayers(reason)
        }
    }

    fun resumeLiveNow(reason: String) {
        Log.i(
            TAG,
            "Live screen resuming ($reason): channel=${currentChannelItem.displayChannelId}"
        )
        isPausedAfterStandby = false
        hasStoppedByLifecycle = false
        standbyStartedElapsedMs = null
        clearStandbySnapshot()
        ps.retryKey++
        if (ps.isDualDisplayMode) livePlayerViewModel.retryDual(uiContext)
        channelViewModel.fetchChannels()
    }

    fun resumeLiveIfStopped(reason: String) {
        if (hasStoppedByLifecycle &&
            powerManager?.isInteractive != false &&
            lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
        ) {
            val startedAt = standbyStartedElapsedMs
            standbyStartedElapsedMs = null
            if (startedAt != null) {
                val durationMs = (SystemClock.elapsedRealtime() - startedAt).coerceAtLeast(0L)
                if (!com.beeregg2001.komorebi.ui.main.shouldAutoResumeAfterStandby(durationMs)) {
                    Log.i(
                        TAG,
                        "Live screen staying paused after long standby (${durationMs}ms, reason=$reason): channel=${currentChannelItem.displayChannelId}"
                    )
                    hasStoppedByLifecycle = false
                    isPausedAfterStandby = true
                    onShowOverlayChange(true)
                    channelViewModel.fetchChannels()
                    return
                }
            }
            resumeLiveNow(reason)
        }
    }

    LaunchedEffect(isDeviceInteractive) {
        if (!isDeviceInteractive) {
            isScreenOff = false
            stopLiveForLifecycle("screen_off_standby", isStandby = true)
        } else {
            resumeLiveIfStopped("screen_on")
        }
    }

    LaunchedEffect(
        currentChannelItem.id,
        ps.currentStreamSource,
        ps.isEdcbDirect,
        ps.retryKey,
        streamRestartQualityKey,
        isSourceInitialized,
        isQualitiesLoaded,
        isTifChannel,
    ) {
        if (powerManager?.isInteractive == false || !isDeviceInteractive) {
            hasStoppedByLifecycle = true
            return@LaunchedEffect
        }
        if (isPausedAfterStandby) {
            return@LaunchedEffect
        }
        if (isTifChannel) {
            livePlayerViewModel.releasePlayers("tif_source_selected")
            return@LaunchedEffect
        }
        if (!isSourceInitialized || !isQualitiesLoaded) return@LaunchedEffect
        if (currentChannelItem.displayChannelId.isBlank() || currentChannelItem.displayChannelId == "null") return@LaunchedEffect

        if (ps.currentQuality.value.isBlank()) return@LaunchedEffect

        if (effectiveAvailableQualities.isNotEmpty() &&
            effectiveAvailableQualities.none { it.value == ps.currentQuality.value }
        ) {
            return@LaunchedEffect
        }

        livePlayerViewModel.playMainChannel(
            uiContext = uiContext,
            channel = currentChannelItem,
            source = ps.currentStreamSource,
            isEdcbDirect = ps.isEdcbDirect,
            quality = ps.currentQuality,
            onPlaybackRequestCommitted = onChannelPlaybackCommitted
        )
        delay(300); mainFocusRequester.safeRequestFocus(TAG)
    }

    LaunchedEffect(
        ps.dualRightChannel?.id,
        ps.currentStreamSource,
        ps.isEdcbDirect,
        ps.isDualDisplayMode,
        dualQualityKey,
        isSourceInitialized,
        isQualitiesLoaded
    ) {
        if (!isSourceInitialized || !isQualitiesLoaded) return@LaunchedEffect

        val rightChannel = ps.dualRightChannel
        if (ps.isDualDisplayMode && rightChannel != null) {
            if (rightChannel.displayChannelId.isBlank() || rightChannel.displayChannelId == "null") return@LaunchedEffect
            if (dualQuality == null || dualQuality.value.isBlank()) return@LaunchedEffect

            livePlayerViewModel.playDualChannel(
                uiContext = uiContext,
                channel = rightChannel,
                source = ps.currentStreamSource,
                isEdcbDirect = ps.isEdcbDirect,
                quality = dualQuality
            )
        } else {
            livePlayerViewModel.stopDualPlayer()
        }
    }

    LaunchedEffect(ps.isDualDisplayMode, ps.activeDualPlayerIndex, mainPlayer, dualPlayer) {
        val mainVol = if (ps.isDualDisplayMode && ps.activeDualPlayerIndex != 0) 0f else 1f
        val dualVol = if (ps.isDualDisplayMode && ps.activeDualPlayerIndex == 1) 1f else 0f
        livePlayerViewModel.setVolumes(mainVol, dualVol)
    }

    LaunchedEffect(isSubtitleEnabled) {
        livePlayerViewModel.setSubtitlesEnabled(isSubtitleEnabled)
    }

    val commentWordCounterSetting by settingsViewModel.commentWordCounter.collectAsState()
    val commentWordCounterEnabled by rememberUpdatedState(commentWordCounterSetting == "ON")
    val jikkyoWordCounter = remember { com.beeregg2001.komorebi.common.JikkyoWordCounter() }
    val currentOnShowToast by rememberUpdatedState(onShowToast)
    DisposableEffect(Unit) {
        onDispose {
            if (commentWordCounterEnabled) {
                jikkyoWordCounter.formatSummary()?.let { currentOnShowToast(it) }
            }
        }
    }

    val runLiveComments = isCommentEnabled && isHeavyUiReady && ps.isPlayerPlaying &&
        !ps.isDualDisplayMode
    LiveDanmakuEffect(
        comments = livePlayerViewModel.liveComments,
        sessionToken = mainSessionToken,
        enabled = runLiveComments,
        fontSizeScale = commentFontSizeScale,
        danmakuView = danmakuViewRef,
        onCommentDisplayed = { text ->
            if (commentWordCounterEnabled) jikkyoWordCounter.record(text)
        },
    )

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) {
                chasePlaybackFence.invalidate()
                chaseLookupJob?.cancel()
                chaseLookupJob = null
                isChasePlaybackResolving = false
                chasePlaybackMessage = null
                recordActionGeneration++
                isRecordActionPending = false
                recordActionMessage = null
            }
            if (event == Lifecycle.Event.ON_PAUSE) {
                if (powerManager?.isInteractive == false) {
                    Log.i(
                        TAG,
                        "Live screen lifecycle ON_PAUSE standby: releasing players for channel=${currentChannelItem.displayChannelId}"
                    )
                    stopLiveForLifecycle("lifecycle_on_pause_standby", isStandby = true)
                }
            } else if (event == Lifecycle.Event.ON_STOP) {
                val isStandby = powerManager?.isInteractive == false
                if (currentKeepPlayingInBackground && !isStandby) {
                    Log.i(
                        TAG,
                        "Live screen lifecycle ON_STOP: keeping audio alive in background for channel=${currentChannelItem.displayChannelId}"
                    )
                } else {
                    val reason = if (isStandby) {
                        "lifecycle_on_stop_standby"
                    } else {
                        "lifecycle_on_stop"
                    }
                    Log.w(
                        TAG,
                        "Live screen lifecycle ON_STOP: reason=$reason, channel=${currentChannelItem.displayChannelId}, " +
                            "state=${lifecycleOwner.lifecycle.currentState}"
                    )
                    stopLiveForLifecycle(reason, isStandby = isStandby)
                }
            } else if (event == Lifecycle.Event.ON_START || event == Lifecycle.Event.ON_RESUME) {
                Log.i(
                    TAG,
                    "Live screen lifecycle ${event.name}: channel=${currentChannelItem.displayChannelId}, " +
                        "wasStopped=$hasStoppedByLifecycle"
                )
                resumeLiveIfStopped(event.name)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(currentChannelItem.id) {
        isPausedAfterStandby = false
        clearStandbySnapshot()
        chasePlaybackFence.invalidate()
        chaseLookupJob?.cancel()
        chaseLookupJob = null
        isChasePlaybackResolving = false
        chasePlaybackMessage = null
        recordActionGeneration++
        isRecordActionPending = false
        recordActionMessage = null
    }

    DisposableEffect(Unit) {
        onDispose {
            clearStandbySnapshot()
            chasePlaybackFence.invalidate()
            chaseLookupJob?.cancel()
            recordActionGeneration++
        }
    }

    LaunchedEffect(currentChannelItem.id, ps.retryKey) {
        onManualOverlayChange(false); onPinnedOverlayChange(false); onShowOverlayChange(true); scrollState.scrollTo(
        0
    )
        delay(PLAYER_CONTROLS_AUTO_HIDE_MS)
        if (!currentIsManualOverlay && !currentIsPinnedOverlay && !currentIsSubMenuOpen) onShowOverlayChange(
            false
        )
    }

    // ユーザー操作 (手元のキー入力) のたびに非表示タイマーを起動し直す。
    // 録画側の lastInteractionTime 再起動と同じ挙動。強制的な再表示は行わない。
    LaunchedEffect(ps.lastInteractionTime) {
        if (currentIsManualOverlay || currentIsPinnedOverlay) return@LaunchedEffect
        delay(PLAYER_CONTROLS_AUTO_HIDE_MS)
        if (!currentIsManualOverlay && !currentIsPinnedOverlay && !currentIsSubMenuOpen) {
            onShowOverlayChange(false)
        }
    }

    LaunchedEffect(Unit) {
        delay(800); isHeavyUiReady = true
    }

    LaunchedEffect(
        isDataBroadcastingActive,
        dataBroadcastingInput.isVirtualRemoteVisible,
        dataBroadcastingInput.virtualRemoteInteractionSequence,
        dataBroadcastingSettings.virtualRemoteMode,
    ) {
        if (isDataBroadcastingActive &&
            dataBroadcastingInput.isVirtualRemoteVisible &&
            dataBroadcastingSettings.virtualRemoteMode != DataBroadcastingVirtualRemoteMode.ALWAYS
        ) {
            delay(10_000L)
            dataBroadcastingInput.closeVirtualRemote()
        }
    }

    LaunchedEffect(
        isDataBroadcastingActive,
        isDataBroadcastingBlank,
        isPiPMode,
        ps.isDualDisplayMode
    ) {
        if (!isDataBroadcastingActive || isDataBroadcastingBlank ||
            isPiPMode || ps.isDualDisplayMode
        ) {
            isB60CaptionSubscribed = false
            dataBroadcastingInput.reset()
        }
    }

    val isUiVisible =
        isSubMenuOpen || isMiniListOpen || showOverlay || isPinnedOverlay || ps.crop.mode != PlayerCropMode.HIDDEN
    // Retry focus belongs to the foreground interactive surface.
    val isRetryFocusBlocked =
        ps.crop.mode != PlayerCropMode.HIDDEN || isMiniListOpen
    var subtitleAvoidanceObstacles by remember { mutableStateOf(emptyList<Rect>()) }
    val subtitleAvoidanceProgressState = animateFloatAsState(
        targetValue = if (showOverlay && subtitleAvoidanceObstacles.isNotEmpty()) 1f else 0f,
        animationSpec = tween(durationMillis = 180),
        label = "liveOverlaySubtitleAvoidance"
    )

    LaunchedEffect(isUiVisible) {
        channelViewModel.setPollingPaused(!isUiVisible)
    }

    LaunchedEffect(isMiniListOpen) {
        if (!isMiniListOpen) {
            isMiniPlayerSelectionPending = false
            if (!currentIsManualOverlay && !currentIsSubMenuOpen && !isPiPMode && ps.crop.mode == PlayerCropMode.HIDDEN) {
                delay(100)
                mainFocusRequester.safeRequestFocusWithRetry(
                    tag = TAG,
                    maxRetries = 6,
                    delayMillis = 80L,
                    isCurrent = {
                        !isMiniListOpen && !currentIsManualOverlay && !currentIsSubMenuOpen &&
                            !isPiPMode && ps.crop.mode == PlayerCropMode.HIDDEN
                    }
                )
            }
        }
    }

    LaunchedEffect(isSubMenuOpen) {
        if (isSubMenuOpen && !isPiPMode) {
            delay(100)
            subMenuFocusRequester.safeRequestFocusWithRetry(
                tag = TAG,
                maxRetries = 6,
                delayMillis = 80L,
                isCurrent = { isSubMenuOpen && !isPiPMode }
            )
        } else if (
            !isPiPMode &&
            !ps.isDualDisplayMode &&
            !currentIsMiniListOpen &&
            !currentIsManualOverlay &&
            !currentIsPinnedOverlay &&
            ps.crop.mode == PlayerCropMode.HIDDEN
        ) {
            delay(120)
            mainFocusRequester.safeRequestFocusWithRetry(
                tag = TAG,
                maxRetries = 6,
                delayMillis = 80L,
                isCurrent = {
                    !isSubMenuOpen && !isPiPMode && !ps.isDualDisplayMode &&
                        !currentIsMiniListOpen && !currentIsManualOverlay &&
                        !currentIsPinnedOverlay && ps.crop.mode == PlayerCropMode.HIDDEN
                }
            )
        }
    }

    LaunchedEffect(currentChannelItem.id, currentChannelItem.displayChannelId) {
        channelViewModel.prefetchChannelLogoUrls(listOf(currentChannelItem))
    }

    LaunchedEffect(displayFlatChannels) {
        if (displayFlatChannels.isNotEmpty()) {
            channelViewModel.prefetchChannelLogoUrls(displayFlatChannels)
        }
    }

    var playerRootOrigin by remember { mutableStateOf(Offset.Zero) }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .onGloballyPositioned { coordinates -> playerRootOrigin = coordinates.positionInRoot() }
            .background(Color.Black)
            .onKeyEvent { keyEvent ->
                if (isPiPMode) return@onKeyEvent false
                if (isDataBroadcastingToggleKeyEvent(keyEvent)) {
                    dataBroadcastingInput.recordInputDevice(keyEvent.nativeKeyEvent.device)
                    dataBroadcastingInput.reset()
                    if (!isDataBroadcastingSupported) {
                        onShowToast("このチャンネルではデータ放送を利用できません")
                        return@onKeyEvent true
                    }
                    if (!isDataBroadcastingActive &&
                        !isDataBroadcastingMode &&
                        !ps.isDualDisplayMode
                    ) {
                        openLocalDataBroadcasting()
                    } else if (isDataBroadcastingActive) {
                        dispatchDataBroadcastingRemoteKey("data")
                    }
                    return@onKeyEvent true
                }
                if (isDataBroadcastingActive && !isDataBroadcastingBlank &&
                    !ps.isDualDisplayMode && !isSubMenuOpen && !isMiniListOpen &&
                    dataBroadcastingInput.handleKeyEvent(
                        keyEvent = keyEvent,
                        scope = scope,
                        onBack = dispatchDataBroadcastingBack,
                        onBlank = { dispatchDataBroadcastingRemoteKey("data") },
                        onColorKey = dispatchDataBroadcastingColorKey,
                        onRemoteKey = dispatchDataBroadcastingRemoteKey,
                    )
                ) {
                    return@onKeyEvent true
                }
                val resumeKeyCode = keyEvent.nativeKeyEvent.keyCode
                if (isPausedAfterStandby &&
                    !isMiniListOpen &&
                    !isSubMenuOpen &&
                    ps.crop.mode == PlayerCropMode.HIDDEN &&
                    (resumeKeyCode == android.view.KeyEvent.KEYCODE_DPAD_CENTER ||
                        resumeKeyCode == android.view.KeyEvent.KEYCODE_ENTER ||
                        resumeKeyCode == android.view.KeyEvent.KEYCODE_NUMPAD_ENTER ||
                        resumeKeyCode == android.view.KeyEvent.KEYCODE_MEDIA_PLAY ||
                        resumeKeyCode == android.view.KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)
                ) {
                    if (keyEvent.type == KeyEventType.KeyUp && keyEvent.nativeKeyEvent.repeatCount == 0) {
                        resumeLiveNow("user_resume_key")
                    }
                    return@onKeyEvent true
                }
                ps.handleKeyEvent(
                    keyEvent = keyEvent,
                    isSubMenuOpen = isSubMenuOpen,
                    isMiniListOpen = isMiniListOpen,
                    showOverlay = showOverlay,
                    isManualOverlay = isManualOverlay,
                    isPinnedOverlay = isPinnedOverlay,
                    currentChannelItem = currentChannelItem,
                    groupedChannels = groupedChannels,
                    scrollState = scrollState,
                    scope = scope,
                    onChannelSelect = onChannelSelect,
                    onShowOverlayChange = onShowOverlayChange,
                    onManualOverlayChange = onManualOverlayChange,
                    onPinnedOverlayChange = onPinnedOverlayChange,
                    onSubMenuToggle = onSubMenuToggle,
                    onMiniListToggle = { open ->
                        if (open) channelBrowserOpenTrace.begin(keyEvent.nativeKeyEvent.eventTime)
                        onMiniListToggle(open)
                    },
                    onShowToast = onShowToast,
                    onPiPRequested = onPiPRequested,
                    onBackPressed = onBackPressed,
                )
            }
    ) {
        if (ps.isDualDisplayMode) {
            DualDisplayPlayer(
                state = ps,
                leftChannel = currentChannelItem,
                getLogoUrl = { channelId -> channelViewModel.getChannelLogoUrl(channelId) },
                shouldCropLogo = shouldCropLogo,
                isMiniListOpen = isMiniListOpen,
                isRetryFocusBlocked = isRetryFocusBlocked,
                mainPlayer = mainPlayer,
                mainVideoWidth = videoWidth,
                mainVideoHeight = videoHeight,
                mainPixelRatio = pixelWidthHeightRatio,
                mainCaptionCue = mainCaptionCue.value,
                mainSuperimposeCue = mainSuperimposeCue.value,
                isMainBuffering = mainRuntimeState.playbackState != Player.STATE_READY,
                dualPlayer = dualPlayer,
                dualVideoWidth = dualVideoWidth,
                dualVideoHeight = dualVideoHeight,
                dualPixelRatio = dualPixelWidthHeightRatio,
                dualCaptionCue = dualCaptionCue.value,
                dualSuperimposeCue = dualSuperimposeCue.value,
                isDualBuffering = dualRuntimeState.playbackState != Player.STATE_READY,
                isSubtitleEnabled = isSubtitleEnabled,
                mainError = mainError,
                onRetryMain = { livePlayerViewModel.retryMain(uiContext); mainFocusRequester.safeRequestFocus(TAG) },
                onRetryDual = { livePlayerViewModel.retryDual(uiContext); mainFocusRequester.safeRequestFocus(TAG) }
            )
        } else {
            if (isDataBroadcastingActive && isB60Channel) {
                DataBroadcastingWebViewOverlay(
                    store = livePlayerViewModel.dataBroadcastingStore,
                    channel = currentChannelItem,
                    inputSource = B60InputSource.ON_AIR,
                    currentMediaTimeSeconds = {
                        (mainPlayer?.currentPosition ?: 0L).coerceAtLeast(0L) / 1000.0
                    },
                    remoteCommand = dataBroadcastingRemoteCommand,
                    onRemoteCommandConsumed = { consumedId ->
                        if (dataBroadcastingRemoteCommand?.id == consumedId) {
                            dataBroadcastingRemoteCommand = null
                        }
                    },
                    onStatus = { status -> Log.d(TAG, "B60: $status") },
                    onMediaPlane = { dataBroadcastingMediaPlane = it },
                    onCaptionSubscription = { tags -> isB60CaptionSubscribed = tags.isNotEmpty() },
                    onBlankModeChanged = { isBlank -> isDataBroadcastingBlank = isBlank },
                    onApplicationExited = exitLocalDataBroadcasting,
                    settings = dataBroadcastingSettings,
                    modifier = Modifier
                        .fillMaxSize()
                        .alpha(if (isDataBroadcastingBlank) 0f else 1f)
                        .zIndex(1f)
                )
            } else if (isB24Channel && (isDataBroadcastingActive || isB24PreloadReady)) {
                B24DataBroadcastingWebViewOverlay(
                    httpClient = livePlayerViewModel.dataBroadcastingHttpClient,
                    konomiBaseUrl = konomiBaseUrl,
                    channel = currentChannelItem,
                    apiQuality = b24ApiQuality,
                    isUserVisible = isDataBroadcastingActive,
                    remoteCommand = if (isDataBroadcastingActive) dataBroadcastingRemoteCommand else null,
                    onRemoteCommandConsumed = { consumedId ->
                        if (dataBroadcastingRemoteCommand?.id == consumedId) {
                            dataBroadcastingRemoteCommand = null
                        }
                    },
                    onStatus = { status -> Log.d(TAG, "B24: $status") },
                    onMediaPlane = { plane ->
                        if (isDataBroadcastingActive) {
                            dataBroadcastingMediaPlane = plane
                        }
                    },
                    onBlankModeChanged = { isBlank ->
                        if (isDataBroadcastingActive) {
                            isDataBroadcastingBlank = isBlank
                        }
                    },
                    onNumericKeyUsageChanged = { active ->
                        if (isDataBroadcastingActive &&
                            active &&
                            !dataBroadcastingInput.isVirtualRemoteVisible &&
                            dataBroadcastingSettings.virtualRemoteMode == DataBroadcastingVirtualRemoteMode.AUTO
                        ) {
                            dataBroadcastingInput.onDataBroadcastingActivated(DataBroadcastingVirtualRemoteMode.AUTO)
                        }
                    },
                    onApplicationExited = exitLocalDataBroadcasting,
                    settings = dataBroadcastingSettings,
                    modifier = Modifier
                        .fillMaxSize()
                        .alpha(if (isDataBroadcastingActive && !isDataBroadcastingBlank) 1f else 0f)
                        .zIndex(if (isDataBroadcastingActive) 3f else -1f)
                )
            }

            val mainPlayerModifier =
                if (isDataBroadcastingActive) {
                    val plane = dataBroadcastingMediaPlane
                    if (isDataBroadcastingBlank) {
                        Modifier.fillMaxSize()
                    } else if (plane == null) {
                        if (isB60Channel) {
                            Modifier
                                .fillMaxSize()
                                .b60MediaPlane(B60_INITIAL_MEDIA_PLANE)
                                .zIndex(2f)
                        } else {
                            Modifier.fillMaxSize()
                        }
                    } else if (plane.visible && plane.width > 0f && plane.height > 0f) {
                        Modifier
                            .fillMaxSize()
                            .b60MediaPlane(plane)
                            .zIndex(2f)
                    } else {
                        Modifier
                            .align(Alignment.TopEnd)
                            .padding(24.dp)
                            .fillMaxWidth(0.34f)
                            .aspectRatio(16f / 9f)
                            .zIndex(2f)
                            .border(1.dp, Color.White.copy(alpha = 0.45f), RoundedCornerShape(4.dp))
                    }
                } else {
                    Modifier.fillMaxSize()
                }

            val mainResizeMode = if (videoWidth > 0 && videoHeight > 0) {
                val ratio = videoWidth.toFloat() / videoHeight.toFloat()
                val isAnamorphic = videoWidth == 1440 && videoHeight == 1080 && pixelWidthHeightRatio == 1.0f
                if (isAnamorphic || ratio >= 1.7f) {
                    AspectRatioFrameLayout.RESIZE_MODE_FILL
                } else {
                    AspectRatioFrameLayout.RESIZE_MODE_FIT
                }
            } else {
                AspectRatioFrameLayout.RESIZE_MODE_FIT
            }
            if (isTifChannel) {
                Box(Modifier.fillMaxSize().focusRequester(mainFocusRequester)
                    .focusable(!isPiPMode && !isMiniListOpen && !isSubMenuOpen && ps.crop.mode == PlayerCropMode.HIDDEN)) {
                    TifLivePlayerScreen(
                        channel = currentChannelItem, groupedChannels = groupedChannels,
                        isMiniListOpen = false, onMiniListToggle = onMiniListToggle,
                        onChannelSelect = onChannelSelect, onChannelPlaybackCommitted = onChannelPlaybackCommitted,
                        showOverlay = false, onShowOverlayChange = onShowOverlayChange,
                        initialCaptions = isSubtitleEnabled, videoOnly = true,
                        pausedExternal = isPausedAfterStandby,
                        externalCommentsEnabled = isCommentEnabled, onExit = onBackPressed,
                    )
                }
            } else PlayerSurface(
                player = mainPlayer,
                resizeMode = mainResizeMode,
                onViewCreated = { mainPlayerView = it },
                onViewUpdated = { mainPlayerView = it },
                modifier = mainPlayerModifier
                    .graphicsLayer {
                        if (ps.crop.isEnabled) {
                            scaleX = ps.crop.zoomPercent / 100f; scaleY = ps.crop.zoomPercent / 100f
                            translationX = size.width * (ps.crop.xPercent / 100f); translationY =
                                size.height * (ps.crop.yPercent / 100f)
                            transformOrigin = when (ps.crop.origin) {
                                PlayerZoomOrigin.TopLeft -> TransformOrigin(0f, 0f)
                                PlayerZoomOrigin.TopRight -> TransformOrigin(1f, 0f)
                                PlayerZoomOrigin.BottomLeft -> TransformOrigin(0f, 1f)
                                PlayerZoomOrigin.BottomRight -> TransformOrigin(1f, 1f)
                            }
                        } else {
                            scaleX = 1f; scaleY = 1f; translationX = 0f; translationY =
                                0f; transformOrigin = TransformOrigin.Center
                        }
                    }
                    .focusRequester(mainFocusRequester)
                    .focusable(!isPiPMode && !isMiniListOpen && !isSubMenuOpen && ps.crop.mode == PlayerCropMode.HIDDEN)
            )

            val isVideoVisible =
                ps.currentStreamSource == StreamSource.MIRAKURUN || ps.currentStreamSource == StreamSource.EDCB || ps.sseStatus == "ONAir"
            if (!isTifChannel && !isVideoVisible) Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black)
            )

            if (!isPiPMode && !isTifChannel) {
                // DanmakuOverlay は SurfaceView なので、自分の領域に先に描かれたウィンドウ内容を
                // 消去する (hole punch)。字幕の Canvas より先に置き、字幕が常に上に描かれるようにする。
                if (isHeavyUiReady && isCommentEnabled) {
                    val danmakuZIndex = if (
                        isDataBroadcastingActive &&
                        (commentEngine == DanmakuEngineMode.DFM_HARDWARE || isEmulator)
                    ) 3.5f else 0f
                    DanmakuOverlay(
                        modifier = Modifier
                            .fillMaxSize()
                            .zIndex(danmakuZIndex),
                        useSoftwareRendering = isEmulator,
                        engineMode = commentEngine,
                        speed = commentSpeed,
                        opacity = commentOpacity,
                        maxLines = commentMaxLines,
                        sessionKey = mainSessionToken,
                        running = runLiveComments,
                        onViewCreated = { handle ->
                            if (mainSessionToken != null) danmakuViewRef.value = handle
                        },
                        onViewReleased = { handle ->
                            if (danmakuViewRef.value?.view === handle.view) danmakuViewRef.value = null
                        },
                    )
                }

                if (isHeavyUiReady) {
                    NativeCaptionOverlay(
                        cue = mainCaptionCue.value,
                        visible = isSubtitleEnabled && !isB60CaptionSubscribed,
                        modifier = Modifier
                            .fillMaxSize()
                            .zIndex(
                                when {
                                    isDataBroadcastingActive -> 4f
                                    showOverlay || isPinnedOverlay || isMiniListOpen || isManualOverlay -> 3f
                                    else -> 0f
                                }
                            ),
                        avoidanceObstacles = subtitleAvoidanceObstacles,
                        avoidanceProgressProvider = { subtitleAvoidanceProgressState.value },
                    )
                }
                if (isHeavyUiReady) {
                    NativeCaptionOverlay(
                        cue = mainSuperimposeCue.value,
                        visible = true,
                        modifier = Modifier.fillMaxSize().zIndex(if (isDataBroadcastingActive) 4f else 0f)
                    )
                }
            }
        }

        androidx.compose.animation.AnimatedVisibility(
            visible = !isPiPMode && ps.crop.mode != PlayerCropMode.HIDDEN,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.zIndex(5f)
        ) {
            LCropOverlay(
                state = ps,
                onClose = {
                    ps.crop.mode = PlayerCropMode.HIDDEN
                    scope.launch {
                        delay(100)
                        if (ps.crop.mode == PlayerCropMode.HIDDEN &&
                            !isPiPMode &&
                            !currentIsSubMenuOpen &&
                            !currentIsMiniListOpen
                        ) {
                            mainFocusRequester.safeRequestFocusWithRetry(TAG)
                        }
                    }
                }
            )
        }

        val mainLoadingPresentation = remember(
            ps.currentStreamSource,
            ps.isEdcbDirect,
            ps.sseStatus,
            ps.sseDetail,
            ps.playerError,
            isMainBuffering,
            hasMainRenderedFirstFrame,
            mainPlaybackState
        ) {
            liveLoadingPresentation(
                streamSource = ps.currentStreamSource,
                isEdcbDirect = ps.isEdcbDirect,
                sseStatus = ps.sseStatus,
                sseDetail = ps.sseDetail,
                playerError = ps.playerError,
                isBuffering = isMainBuffering,
                hasRenderedFirstFrame = hasMainRenderedFirstFrame,
                isPlaybackReady = mainPlaybackState == Player.STATE_READY,
                statusLoadingText = AppStrings.STATUS_LOADING
            )
        }

        androidx.compose.animation.AnimatedVisibility(
            visible = !isTifChannel && !isPiPMode && !ps.isDualDisplayMode && ps.playerError == null &&
                !isPausedAfterStandby &&
                (mainLoadingPresentation.isVisible || isChannelSwitchDebouncing),
            enter = fadeIn(),
            exit = fadeOut(),
        ) {
            PlaybackLoadingNotice(
                message = if (isChannelSwitchDebouncing) currentChannelItem.name else mainLoadingPresentation.message,
                loading = !isChannelSwitchDebouncing,
            )
        }

        androidx.compose.animation.AnimatedVisibility(
            visible = !isPiPMode && !ps.isDualDisplayMode && isPausedAfterStandby && ps.playerError == null,
            enter = fadeIn(),
            exit = fadeOut(),
        ) {
            StandbyPausedOverlay(
                snapshot = standbySnapshot,
                channelName = currentChannelItem.name,
                programTitle = currentChannelItem.programPresent?.title,
            )
        }

        val isSignalInfoOverlayVisible =
            !isPiPMode && !ps.isDualDisplayMode && ps.isSignalInfoVisible && ps.playerError == null && !isUiVisible
        DisposableEffect(livePlayerViewModel, isSignalInfoOverlayVisible) {
            livePlayerViewModel.setSignalInfoEnabled(isSignalInfoOverlayVisible)
            onDispose {
                if (isSignalInfoOverlayVisible) {
                    livePlayerViewModel.setSignalInfoEnabled(false)
                }
            }
        }
        androidx.compose.animation.AnimatedVisibility(
            visible = isSignalInfoOverlayVisible,
            enter = fadeIn(),
            exit = fadeOut()
        ) {
            val signalInfo by livePlayerViewModel.mainSignalInfo.collectAsState()
            SignalInfoOverlay(signalInfo)
        }

        androidx.compose.animation.AnimatedVisibility(
            visible = !isPiPMode && !ps.isDualDisplayMode && ps.playerError == null &&
                (isPinnedOverlay || (showOverlay && !isManualOverlay)) &&
                !isMiniListOpen && !isSubMenuOpen && ps.crop.mode == PlayerCropMode.HIDDEN,
            enter = fadeIn(),
            exit = fadeOut(),
        ) {
            StatusOverlay(
                channel = currentChannelItem,
                logoUrl = sharedCurrentLogoUrl,
                shouldCropLogo = shouldCropLogo,
                timeFormatSetting = timeFormat,
                isRecording = isRecording,
                clockMode = playerClockMode,
            )
        }

        androidx.compose.animation.AnimatedVisibility(
            visible = !isPiPMode && !ps.isDualDisplayMode && showOverlay && ps.playerError == null &&
                !isMiniListOpen && !isSubMenuOpen && ps.crop.mode == PlayerCropMode.HIDDEN,
            enter = slideInVertically(initialOffsetY = { it }) + fadeIn(),
            exit = slideOutVertically(targetOffsetY = { it }) + fadeOut()
        ) {
            LiveOverlayUI(
                channel = currentChannelItem,
                programTitle = currentChannelItem.programPresent?.title
                    ?: AppStrings.PROGRAM_INFO_NONE,
                logoUrl = sharedCurrentLogoUrl,
                shouldCropLogo = shouldCropLogo,
                showDesc = isManualOverlay,
                isRecording = isRecording,
                scrollState = scrollState,
                timeFormatSetting = timeFormat,
                restingRootOrigin = playerRootOrigin,
                onAvoidanceObstaclesChanged = { obstacles ->
                    if (showOverlay && subtitleAvoidanceObstacles != obstacles) {
                        subtitleAvoidanceObstacles = obstacles
                    }
                },
            )
        }

        val topRecentRecordings = remember(recentRecordings) { recentRecordings.take(10) }
        PreparedPlayerPanel(
            visible = !isPiPMode && isMiniListOpen && ps.playerError == null,
            contentKey = currentChannelItem.id,
            prepare = !isPiPMode && !ps.isDualDisplayMode && ps.playerError == null &&
                showOverlay && !isManualOverlay && !isSubMenuOpen &&
                ps.crop.mode == PlayerCropMode.HIDDEN,
            preparationDelayMs = 350L,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxSize()
        ) { isActive ->
            ChannelListOverlay(
                groupedChannels = groupedChannels,
                recentChannels = displayLastWatchedChannels,
                recentRecordings = topRecentRecordings,
                backendType = backendType,
                konomiIp = konomiIp,
                konomiPort = konomiPort,
                currentChannelId = currentChannelItem.id,
                onChannelSelect = { selectedChannel ->
                    val enterMiniPlayer = isMiniPlayerSelectionPending
                    isMiniPlayerSelectionPending = false
                    if (!ps.isDualDisplayMode) onChannelSelect(selectedChannel) else {
                        if (ps.activeDualPlayerIndex == 0) onChannelSelect(selectedChannel) else ps.dualRightChannel =
                            selectedChannel
                    }
                    onMiniListToggle(false)
                    if (enterMiniPlayer) {
                        onPiPRequested()
                    } else {
                        chaseLookupJob = scope.launch {
                            delay(200)
                            mainFocusRequester.safeRequestFocus(TAG)
                        }
                    }
                },
                onRecordingSelect = { program ->
                    val enterMiniPlayer = isMiniPlayerSelectionPending
                    isMiniPlayerSelectionPending = false
                    onMiniListToggle(false)
                    onChasePlaybackSelect(program)
                    if (enterMiniPlayer) onPiPRequested()
                },
                logoUrls = channelLogoUrls,
                shouldCropLogo = shouldCropLogo,
                focusRequester = listFocusRequester,
                onFirstDraw = channelBrowserOpenTrace::firstDraw,
                onInitialFocus = channelBrowserOpenTrace::initialFocus,
                isActive = isActive,
            )
        }

        AnimatedVisibility(
            visible = !isPiPMode && isSubMenuOpen && ps.playerError == null,
            enter = slideInVertically(initialOffsetY = { -it }) + fadeIn(),
            exit = slideOutVertically(targetOffsetY = { -it }) + fadeOut()
        ) {
            LiveTopSubMenuUI(
                mainBackendType = mainBackendType,
                currentStreamSource = ps.currentStreamSource,
                isEdcbDirect = ps.isEdcbDirect,
                availableSources = availableSources,
                currentAudioMode = ps.currentAudioMode,
                isSubtitleEnabled = isSubtitleEnabled,
                subtitleLanguages = activeSubtitleLanguages,
                currentSubtitleLanguageId = currentSubtitleLanguageId,
                currentQuality = ps.currentQuality,
                isCommentEnabled = isCommentEnabled,
                isLCropEnabled = ps.crop.isEnabled,
                isRecording = isRecording,
                canStartChasePlayback = currentRecordingProgram != null && !isChasePlaybackResolving,
                isChasePlaybackResolving = isChasePlaybackResolving,
                chasePlaybackMessage = chasePlaybackMessage,
                isRecordActionSubmitting = isRecordActionSubmitting || isRecordActionPending,
                recordActionMessage = recordActionMessage,
                isSignalInfoVisible = ps.isSignalInfoVisible,
                hdrRenderMode = hdrRenderMode,
                isHdrToSdrToneMappingSupported = isHdrToSdrToneMappingSupported && isHlgContent,
                isDualDisplayMode = ps.isDualDisplayMode,
                isDataBroadcastingAvailable = isDataBroadcastingSupported,
                groupedChannels = groupedChannels,
                currentChannelId = currentChannelItem.id,
                onMiniPlayerSelectionRequested = {
                    isMiniPlayerSelectionPending = true
                    onSubMenuToggle(false)
                    onMiniListToggle(true)
                },
                onDualDisplayToggle = {
                    ps.isDualDisplayMode = !ps.isDualDisplayMode
                    if (ps.isDualDisplayMode) {
                        ps.activeDualPlayerIndex = 1
                        if ((ps.currentStreamSource == StreamSource.MIRAKURUN || ps.currentStreamSource == StreamSource.EDCB) && allowMirakurunDual != "ON") {
                            ps.previousStreamSource = ps.currentStreamSource
                            if (availableSources.contains(StreamSource.KONOMITV)) {
                                ps.currentStreamSource = StreamSource.KONOMITV
                                onShowToast("負荷軽減のためKonomiTVソースに切り替えました")
                            }
                        }
                    } else {
                        ps.activeDualPlayerIndex = 0
                        ps.dualRightChannel = null
                        ps.leftScreenWeight = 1f
                        ps.rightScreenWeight = 1f
                        if (ps.previousStreamSource != null) {
                            if (availableSources.contains(ps.previousStreamSource!!)) {
                                ps.currentStreamSource = ps.previousStreamSource!!
                                onShowToast("元のストリーミングソースに復帰しました")
                            }
                            ps.previousStreamSource = null
                        }
                    }
                },
                onSwapScreens = {
                    if (ps.dualRightChannel != null) {
                        val temp = currentChannelItem
                        onChannelSelect(ps.dualRightChannel!!)
                        ps.dualRightChannel = temp
                    }
                },
                onChannelSelect = { selectedChannel ->
                    if (!ps.isDualDisplayMode || ps.activeDualPlayerIndex == 0) {
                        onChannelSelect(selectedChannel)
                    } else {
                        ps.dualRightChannel = selectedChannel
                    }
                },
                onChasePlayback = {
                    if (!isChasePlaybackResolving) {
                        val request = chasePlaybackFence.begin(currentChannelItem.id)
                        isChasePlaybackResolving = true
                        chasePlaybackMessage = "録画を確認中…"
                        recordActionMessage = null
                        chaseLookupJob = scope.launch {
                            try {
                                val result = currentRecordingProgram?.let(ChaseRecordingLookupResult::Found)
                                    ?: recordViewModel.fetchCurrentRecordingForChannel(currentChannelItem)
                                if (!chasePlaybackFence.isCurrent(request, latestCurrentChannelId)) return@launch
                                when (result) {
                                    is ChaseRecordingLookupResult.Found -> {
                                        chasePlaybackMessage = null
                                        onSubMenuToggle(false)
                                        onChasePlaybackSelect(result.program)
                                    }
                                    ChaseRecordingLookupResult.Unavailable -> {
                                        chasePlaybackMessage = "再生できる録画がまだありません。再試行できます"
                                    }
                                    is ChaseRecordingLookupResult.Failure -> {
                                        chasePlaybackMessage = "${result.failure.message} [${result.failure.code}]"
                                    }
                                }
                            } finally {
                                if (chasePlaybackFence.isCurrent(request, latestCurrentChannelId)) {
                                    isChasePlaybackResolving = false
                                    chaseLookupJob = null
                                }
                            }
                        }
                    }
                },
                onRecordToggle = {
                    if (isRecordActionPending || reserveViewModel.isSingleReservationSubmitting.value) return@LiveTopSubMenuUI
                    chasePlaybackMessage = null
                    if (isRecording && activeReserve == null) {
                        recordActionMessage = "この録画はここから停止できません。 [RECORDING_MANAGED_EXTERNALLY]"
                        return@LiveTopSubMenuUI
                    }
                    val presentProgramId = currentChannelItem.programPresent?.id
                    if (!isRecording && presentProgramId == null) {
                        recordActionMessage = "現在の番組情報を取得できないため、録画予約できません。 [PROGRAM_UNAVAILABLE]"
                        return@LiveTopSubMenuUI
                    }
                    val requestGeneration = ++recordActionGeneration
                    val requestedChannelId = currentChannelItem.id
                    isRecordActionPending = true
                    recordActionMessage = "録画予約を処理中…"
                    fun handleResult(result: SingleReservationResult) {
                        if (requestGeneration != recordActionGeneration ||
                            requestedChannelId != latestCurrentChannelId
                        ) return
                        isRecordActionPending = false
                        recordActionMessage = when (result) {
                            SingleReservationResult.Success ->
                                if (isRecording) "録画予約を取り消しました" else "録画予約を追加しました"
                            is SingleReservationResult.Failure ->
                                "${result.failure.message} [${result.failure.code}]"
                            SingleReservationResult.AlreadySubmitting -> "録画予約を処理中…"
                        }
                    }
                    if (isRecording) {
                        reserveViewModel.deleteReservation(activeReserve!!.id, ::handleResult)
                    } else {
                        reserveViewModel.addReserve(presentProgramId!!, ::handleResult)
                    }
                },
                onSignalInfoToggle = {
                    ps.isSignalInfoVisible = !ps.isSignalInfoVisible
                },
                onHdrRenderModeToggle = {
                    val nextMode = if (hdrRenderMode == "SDR_TONE_MAP") "ORIGINAL" else "SDR_TONE_MAP"
                    livePlayerViewModel.setHdrRenderMode(uiContext, nextMode)
                    onShowToast(
                        if (nextMode == "SDR_TONE_MAP") {
                            "HDR 表示：ハードウェア SDR 変換を確認中"
                        } else {
                            "HDR 表示：HLG そのまま"
                        }
                    )
                },
                onDataBroadcastingToggle = {
                    openLocalDataBroadcasting()
                    onSubMenuToggle(false)
                },
                availableQualities = effectiveAvailableQualities,
                focusRequester = subMenuFocusRequester,
                logoUrls = channelLogoUrls,
                shouldCropLogo = shouldCropLogo,
                onTifSourceSelect = if (hasTifSource) ({ isTifChannel = true; onSubMenuToggle(false) }) else null,
                isTifSource = isTifChannel,
                onSourceSelect = { source, isDirect ->
                    isTifChannel = false
                    ps.currentStreamSource = source
                    ps.isEdcbDirect = isDirect
                    onSubMenuToggle(false)
                },
                onAudioToggle = {
                    val nextAudioMode =
                        if (ps.currentAudioMode == AudioMode.MAIN) AudioMode.SUB else AudioMode.MAIN
                    val switched = if (ps.currentQuality.isRawMmts) {
                        livePlayerViewModel.switchMainRawMmtsAudio(
                            mainAudio = nextAudioMode == AudioMode.MAIN
                        )
                    } else {
                        mainPlayer?.let { player ->
                            val tracks = player.currentTracks.groups
                                .filter { it.type == C.TRACK_TYPE_AUDIO }
                            if (tracks.size >= 2) {
                                player.trackSelectionParameters =
                                    player.trackSelectionParameters.buildUpon()
                                        .clearOverridesOfType(C.TRACK_TYPE_AUDIO)
                                        .addOverride(
                                            TrackSelectionOverride(
                                                tracks[if (nextAudioMode == AudioMode.SUB) 1 else 0].mediaTrackGroup,
                                                0
                                            )
                                        )
                                        .build()
                            }
                        }
                        true
                    }
                    if (switched) {
                        ps.currentAudioMode = nextAudioMode
                        onShowToast(
                            "音声: ${if (nextAudioMode == AudioMode.MAIN) "主音声" else "副音声"}"
                        )
                    } else {
                        onShowToast("選択した音声トラックはこの放送では利用できません")
                    }
                },
                onSubtitleToggle = {
                    subtitleEnabledState.value = !subtitleEnabledState.value
                    onShowToast(
                        String.format(
                            AppStrings.TOAST_SUBTITLE_CHANGED,
                            if (subtitleEnabledState.value) AppStrings.STATE_SHOW else AppStrings.STATE_HIDE
                        )
                    )
                },
                onSubtitleLanguageToggle = {
                    val nextLanguageId = if (currentSubtitleLanguageId == 1) 2 else 1
                    livePlayerViewModel.setSubtitleLanguage(nextLanguageId)
                    val selectedLanguage = activeSubtitleLanguages.firstOrNull { it.id == nextLanguageId }
                    onShowToast(
                        "字幕言語: 第${nextLanguageId}言語" +
                            (selectedLanguage?.let { "・${it.displayName}" } ?: "")
                    )
                },
                onQualitySelect = {
                    val switchingFromTif = isTifChannel
                    if (switchingFromTif) {
                        isTifChannel = false
                    }
                    if (ps.currentQuality != it || switchingFromTif) {
                        val switchedInPlace = !switchingFromTif && ps.currentQuality.isRawMmts && it.isRawMmts &&
                            livePlayerViewModel.switchRawMmtsLayer(
                                quality = it,
                                mainAudio = ps.currentAudioMode == AudioMode.MAIN
                            )
                        if (switchedInPlace || switchingFromTif || !ps.currentQuality.isRawMmts || !it.isRawMmts) {
                            ps.currentQuality = it
                            if (!it.isRawMmts) livePlayerViewModel.saveLiveQuality(it.value)
                            if (!switchedInPlace) ps.retryKey++
                            onShowToast(
                                if (switchedInPlace) {
                                    "${it.label}へ切り替えます"
                                } else {
                                    String.format(AppStrings.TOAST_QUALITY_CHANGED, it.label)
                                }
                            )
                        } else {
                            onShowToast("映像と音声の切替準備がまだ完了していません。しばらくして再試行してください")
                        }
                    }
                    onSubMenuToggle(false)
                },
                onCommentToggle = {
                    isCommentEnabled = !isCommentEnabled
                    onShowToast(
                        String.format(
                            AppStrings.TOAST_COMMENT_CHANGED,
                            if (isCommentEnabled) AppStrings.STATE_SHOW else AppStrings.STATE_HIDE
                        )
                    )
                },
                onLCropToggle = {
                    ps.crop.isEnabled = !ps.crop.isEnabled
                    if (ps.crop.isEnabled) {
                        ps.crop.mode = PlayerCropMode.MENU
                        onSubMenuToggle(false)
                    } else {
                        ps.crop.mode = PlayerCropMode.HIDDEN
                        ps.crop.zoomPercent = 100f; ps.crop.xPercent = 0f; ps.crop.yPercent = 0f
                        ps.crop.origin = PlayerZoomOrigin.TopRight
                    }
                },
                onCloseMenu = {
                    onSubMenuToggle(false)
                },
                onPiPRequested = onPiPRequested,
                onScreenOff = { isScreenOff = true },
            )
        }

        LaunchedEffect(mainPlayer, isScreenOff) {
            mainPlayer?.let { player ->
                player.trackSelectionParameters = player.trackSelectionParameters
                    .buildUpon()
                    .setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, isScreenOff)
                    .build()
            }
        }

        if (isScreenOff && !isPiPMode) {
            com.beeregg2001.komorebi.ui.player.PlayerScreenOffOverlay(
                onDismiss = { isScreenOff = false },
            )
        }

        androidx.compose.animation.AnimatedVisibility(
            visible = !isPiPMode &&
                !ps.isDualDisplayMode &&
                isDataBroadcastingActive &&
                !isDataBroadcastingBlank &&
                dataBroadcastingInput.isVirtualRemoteVisible,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.zIndex(10f),
        ) {
            DataBroadcastingVirtualRemoteBarOverlay(
                selectedKey = dataBroadcastingInput.selectedVirtualKey,
                isFocused = dataBroadcastingInput.isVirtualRemoteFocused,
                onKeyClick = { virtualKey ->
                    dataBroadcastingInput.dispatchVirtualKey(
                        key = virtualKey,
                        onBack = dispatchDataBroadcastingBack,
                        onBlank = { dispatchDataBroadcastingRemoteKey("data") },
                        onColorKey = dispatchDataBroadcastingColorKey,
                        onRemoteKey = dispatchDataBroadcastingRemoteKey,
                    )
                },
                onDismiss = {
                    dataBroadcastingInput.closeVirtualRemote()
                }
            )
        }

        if (!isPiPMode && !ps.isDualDisplayMode && ps.playerError != null) {
            LiveErrorDialog(
                ps.playerError!!,
                { livePlayerViewModel.retry(); ps.retry() },
                onBackPressed,
                onCheckCapabilities = if (mainErrorIsCapabilityRelated) onCheckDeviceCapabilities else null
            )
        }
    }
}
