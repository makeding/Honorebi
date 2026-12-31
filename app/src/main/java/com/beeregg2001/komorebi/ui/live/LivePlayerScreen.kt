@file:OptIn(UnstableApi::class, ExperimentalAnimationApi::class, ExperimentalComposeUiApi::class)

package com.beeregg2001.komorebi.ui.live

import moe.huggy.honorebi.ui.mobile.mobileBroadcastViewport

import com.beeregg2001.komorebi.ui.player.PlaybackLoadingNotice

import moe.huggy.honorebi.media.live.LivePlaybackSession
import android.os.Build
import android.os.SystemClock
import android.util.Log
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
import moe.huggy.honorebi.ui.input.LocalRemoteInputHost
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import com.beeregg2001.komorebi.R
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.*
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.AspectRatioFrameLayout
import com.beeregg2001.komorebi.data.remote.HonomiRemoteSubtitleLanguage
import com.beeregg2001.komorebi.media.RemotePlaybackCapabilities
import com.beeregg2001.komorebi.media.playback.needsMpeg2Transcoding
import com.beeregg2001.komorebi.media.SystemMediaSession
import androidx.tv.material3.*
import com.beeregg2001.komorebi.data.SettingsRepository
import com.beeregg2001.komorebi.viewmodel.*
import com.beeregg2001.komorebi.common.safeRequestFocus
import com.beeregg2001.komorebi.common.safeRequestFocusWithRetry
import com.beeregg2001.komorebi.ui.focus.awaitNextFrame
import com.beeregg2001.komorebi.data.jikkyo.isKouhakuSimulcast
import com.beeregg2001.komorebi.data.model.AudioMode
import com.beeregg2001.komorebi.data.model.Channel
import com.beeregg2001.komorebi.data.model.RecordedProgram
import com.beeregg2001.komorebi.data.model.StreamQuality
import com.beeregg2001.komorebi.data.model.StreamSource
import com.beeregg2001.komorebi.media.subtitle.NativeCaptionCue
import com.beeregg2001.komorebi.ui.player.PlayerShellSubtitleLayer
import com.beeregg2001.komorebi.ui.player.PlayerSubtitleMode
import com.beeregg2001.komorebi.ui.player.SharedDataBroadcastingVirtualRemoteHost
import com.beeregg2001.komorebi.ui.video.player.playerCropTransform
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
import androidx.lifecycle.compose.collectAsStateWithLifecycle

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
    liveSession: LivePlaybackSession,
    timeFormat: String = "24H",
    isDataBroadcastingMode: Boolean = false,
    onDataBroadcastingBack: () -> Unit = {},
    onDataBroadcastingColorKey: (DataBroadcastingColorKey) -> Unit = {}
) {
    val uiContext = LocalContext.current
    val colors = KomorebiTheme.colors
    val scope = rememberCoroutineScope()

    val mobile = moe.huggy.honorebi.ui.mobile.LocalMobilePlayer.current
    val ps = rememberLivePlayerState(uiContext)
    var isScreenOff by remember { mutableStateOf(false) }
    val isDeviceInteractive = com.beeregg2001.komorebi.media.LocalDeviceInteractive.current
    val powerAllowed = com.beeregg2001.komorebi.ui.video.player.rememberPlaybackPowerAllowed()
    val lifecycleOwner = LocalLifecycleOwner.current
    val currentKeepPlayingInBackground =
        com.beeregg2001.komorebi.media.LocalBackgroundAudioPlaybackEnabled.current
    val hasStoppedByLifecycle by liveSession.stoppedByLifecycle.collectAsState()
    val channelBrowserOpenTrace = remember { ChannelBrowserOpenTrace() }

    val groupedChannels by channelViewModel.groupedChannels.collectAsStateWithLifecycle()
    val lastWatchedChannels by channelViewModel.lastWatchedChannels.collectAsStateWithLifecycle()
    val channelNavigation = remember(channel, groupedChannels, lastWatchedChannels) {
        deriveLiveChannelNavigation(channel, groupedChannels, lastWatchedChannels)
    }
    val displayFlatChannels = channelNavigation.flatChannels
    val displayLastWatchedChannels = channelNavigation.recentChannels
    val currentChannelItem = channelNavigation.currentChannel
    val hasTifSource = usesLiveOsd(currentChannelItem.id, currentChannelItem.type)
    var isTifChannel by remember(currentChannelItem.id) { mutableStateOf(hasTifSource) }

    val playerClockMode by settingsViewModel.playerClockMode.collectAsStateWithLifecycle()
    val showLiveProgramTransitionTitle by settingsViewModel.showLiveProgramTransitionTitle.collectAsStateWithLifecycle()
    val dataBroadcastingSettings by settingsViewModel.dataBroadcastingSettings.collectAsStateWithLifecycle()
    val mirakurunIp by settingsViewModel.mirakurunIp.collectAsStateWithLifecycle()
    val mirakurunPort by settingsViewModel.mirakurunPort.collectAsStateWithLifecycle()
    val edcbIp by settingsViewModel.edcbIp.collectAsStateWithLifecycle()
    val edcbPort by settingsViewModel.edcbPort.collectAsStateWithLifecycle()
    val backendType by settingsViewModel.backendType.collectAsStateWithLifecycle()
    val konomiIp by settingsViewModel.konomiIp.collectAsStateWithLifecycle()
    val konomiPort by settingsViewModel.konomiPort.collectAsStateWithLifecycle()

    val availableSources by liveSession.availableSources.collectAsStateWithLifecycle()
    val currentLogoUrl by liveSession.currentLogoUrl.collectAsStateWithLifecycle()
    val channelLogoUrls by channelViewModel.channelLogoUrls.collectAsStateWithLifecycle()
    val shouldCropLogo by liveSession.shouldCropLogo.collectAsStateWithLifecycle()
    val mainBackendType by liveSession.mainBackendType.collectAsStateWithLifecycle()
    val sharedCurrentLogoUrl = remember(channelLogoUrls, currentChannelItem, currentLogoUrl) {
        channelLogoUrls.logoUrlFor(currentChannelItem).ifBlank { currentLogoUrl }
    }

    val commentSpeedStr by settingsViewModel.commentSpeed.collectAsStateWithLifecycle()
    val commentFontSizeStr by settingsViewModel.commentFontSize.collectAsStateWithLifecycle()
    val commentOpacityStr by settingsViewModel.commentOpacity.collectAsStateWithLifecycle()
    val commentMaxLinesStr by settingsViewModel.commentMaxLines.collectAsStateWithLifecycle()
    val commentDefaultDisplayStr by settingsViewModel.commentDefaultDisplay.collectAsStateWithLifecycle()
    val commentEngineStr by settingsViewModel.commentEngine.collectAsStateWithLifecycle()
    val audioOutputMode by settingsViewModel.audioOutputMode.collectAsStateWithLifecycle()
    val hdrRenderMode by liveSession.hdrRenderMode.collectAsStateWithLifecycle()
    val isHdrToSdrToneMappingSupported = remember(liveSession) {
        liveSession.isHdrToSdrToneMappingSupported
    }
    val liveSubtitleDefaultStr by settingsViewModel.liveSubtitleDefault.collectAsStateWithLifecycle()
    val allowMirakurunDual by settingsViewModel.labAllowMirakurunDual.collectAsStateWithLifecycle()

    val commentSpeed = commentSpeedStr.toFloatOrNull() ?: 1.0f
    val commentFontSizeScale = commentFontSizeStr.toFloatOrNull() ?: 1.0f
    val commentOpacity = commentOpacityStr.toFloatOrNull() ?: 1.0f
    val mobileOpacity = if (mobile != null) remember(commentOpacity) {
        moe.huggy.honorebi.ui.mobile.MobileCommentOpacity(commentOpacity, settingsViewModel::updateCommentOpacity)
    } else null
    val commentMaxLines = commentMaxLinesStr.toIntOrNull() ?: 0
    val commentEngine = remember(commentEngineStr) { DanmakuEngineMode.fromId(commentEngineStr) }

    var isCommentEnabled by rememberSaveable(commentDefaultDisplayStr) {
        mutableStateOf(commentDefaultDisplayStr == "ON")
    }
    val subtitleEnabledState =
        rememberSaveable(liveSubtitleDefaultStr) { mutableStateOf(liveSubtitleDefaultStr == "ON") }
    val isSubtitleEnabled by subtitleEnabledState
    var isMiniPlayerSelectionPending by rememberSaveable { mutableStateOf(false) }

    val reserves by reserveViewModel.reserves.collectAsStateWithLifecycle()
    val recentRecordings by recordViewModel.recentRecordings.collectAsStateWithLifecycle()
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
    val isRecordActionSubmitting by reserveViewModel.isSingleReservationSubmitting.collectAsStateWithLifecycle()

    val currentIsManualOverlay by rememberUpdatedState(isManualOverlay)
    val currentIsPinnedOverlay by rememberUpdatedState(isPinnedOverlay)
    val currentIsSubMenuOpen by rememberUpdatedState(isSubMenuOpen)
    val currentIsMiniListOpen by rememberUpdatedState(isMiniListOpen)

    var isHeavyUiReady by remember { mutableStateOf(mobile != null) }
    val isEmulator =
        remember { Build.FINGERPRINT.startsWith("generic") || Build.MODEL.contains("google_sdk") || Build.PRODUCT == "google_sdk" }

    val danmakuViewRef = remember { mutableStateOf<DanmakuViewHandle?>(null) }
    val mainPlayer by liveSession.mainPlayer.collectAsStateWithLifecycle()
    val dualPlayer by liveSession.dualPlayer.collectAsStateWithLifecycle()
    val mainRuntimeState by liveSession.mainRuntimeState.collectAsStateWithLifecycle()
    val isHlgContent = rememberHlgToneMappingContent(mainRuntimeState.tracks, currentChannelItem.id)
    val dualRuntimeState by liveSession.dualRuntimeState.collectAsStateWithLifecycle()
    val isMainPlaying = mainRuntimeState.isPlaying
    val isDualPlaying = dualRuntimeState.isPlaying
    com.beeregg2001.komorebi.ui.screensaver.TrackPlayerIdle(
        mainPlayer, currentChannelItem.programPresent?.title.orEmpty(), currentChannelItem.name,
    )
    com.beeregg2001.komorebi.ui.screensaver.TrackPlayerIdle(
        dualPlayer, ps.dualRightChannel?.programPresent?.title.orEmpty(), ps.dualRightChannel?.name.orEmpty(),
    )
    val mainSessionToken by liveSession.mainSessionToken.collectAsStateWithLifecycle()
    val dualSessionToken by liveSession.dualSessionToken.collectAsStateWithLifecycle()
    val mainSubtitleLanguages by liveSession.mainSubtitleLanguages.collectAsStateWithLifecycle()
    val dualSubtitleLanguages by liveSession.dualSubtitleLanguages.collectAsStateWithLifecycle()
    val currentSubtitleLanguageId by liveSession.currentSubtitleLanguageId.collectAsStateWithLifecycle()

    val previousChannel = channelNavigation.previousChannel
    val nextChannel = channelNavigation.nextChannel
    val activeSubtitleLanguages = if (ps.isDualDisplayMode && ps.activeDualPlayerIndex == 1) {
        dualSubtitleLanguages
    } else {
        mainSubtitleLanguages
    }
    val mainCaptionEvents = remember(liveSession) {
        liveSession.mainSubtitleEvents.filter {
            it.type == NativeCaptionCue.TYPE_CAPTION
        }
    }
    val mainSuperimposeEvents = remember(liveSession) {
        liveSession.mainSubtitleEvents.filter {
            it.type == NativeCaptionCue.TYPE_SUPERIMPOSE
        }
    }
    val dualCaptionEvents = remember(liveSession) {
        liveSession.dualSubtitleEvents.filter {
            it.type == NativeCaptionCue.TYPE_CAPTION
        }
    }
    val dualSuperimposeEvents = remember(liveSession) {
        liveSession.dualSubtitleEvents.filter {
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

    val mainError by liveSession.mainPlayerError.collectAsStateWithLifecycle()
    val mainErrorIsCapabilityRelated by liveSession.mainPlayerErrorIsCapabilityRelated.collectAsStateWithLifecycle()
    val mainStatus by liveSession.mainSseStatus.collectAsStateWithLifecycle()
    val mainDetail by liveSession.mainSseDetail.collectAsStateWithLifecycle()
    val dualStatus by liveSession.dualSseStatus.collectAsStateWithLifecycle()
    val dualDetail by liveSession.dualSseDetail.collectAsStateWithLifecycle()

    val availableQualities by liveSession.availableQualities.collectAsStateWithLifecycle(initialValue = StreamQuality.DEFAULT_QUALITIES)
    val currentRawMmtsQualities by liveSession.mainRawMmtsQualities.collectAsStateWithLifecycle()
    val isQualitiesLoaded by liveSession.isQualitiesLoaded.collectAsStateWithLifecycle()
    val effectiveAvailableQualities = remember(availableQualities, currentChannelItem, currentRawMmtsQualities, ps.currentStreamSource) {
        effectiveLiveQualities(availableQualities, currentChannelItem, currentRawMmtsQualities, ps.currentStreamSource)
    }
    val streamRestartQualityKey = if (ps.currentQuality.isRawMmts) {
        StreamQuality.RAW_MMTS_PRIMARY_VALUE
    } else {
        ps.currentQuality.value
    }

    val currentLiveQualityStr by settingsViewModel.liveQuality.collectAsStateWithLifecycle()
    val dualQuality = ps.dualRightChannel?.let {
        liveSlotQuality(
            availableQualities,
            it,
            currentLiveQualityStr,
            ps.currentStreamSource,
            preferRawMmts = com.beeregg2001.komorebi.ui.setting.DeviceCapabilityDetector.shouldPreferRawMmtsForChannel(
                uiContext,
                it,
            ),
        )
    }
    val dualQualityKey = dualQuality?.let {
        if (it.isRawMmts) StreamQuality.RAW_MMTS_PRIMARY_VALUE else it.value
    }
    val isB60Channel = ps.currentStreamSource != StreamSource.EPGSTATION && currentChannelItem.type.equals("BS4K", ignoreCase = true)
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
        liveSlotQuality(
            availableQualities,
            currentChannelItem,
            currentLiveQualityStr,
            ps.currentStreamSource,
            preferRawMmts = com.beeregg2001.komorebi.ui.setting.DeviceCapabilityDetector.shouldPreferRawMmtsForChannel(
                uiContext,
                currentChannelItem,
            ),
        ).value
    }
    var isB24PreloadReady by remember(currentChannelItem.id, b24ApiQuality) { mutableStateOf(false) }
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
            if (mobile == null) {
                dataBroadcastingInput.onDataBroadcastingActivated(dataBroadcastingSettings.virtualRemoteMode)
                if (!hasShownDataBroadcastingHint) {
                    hasShownDataBroadcastingHint = true
                    onShowToast(
                        uiContext.getString(R.string.live_screen_remote_hint)
                    )
                }
            }
        }
    }

    var isSourceInitialized by remember { mutableStateOf(false) }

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

    val toggleLiveAudio: () -> Unit = {
        val nextAudioMode =
            if (ps.currentAudioMode == AudioMode.MAIN) AudioMode.SUB else AudioMode.MAIN
        val switched = if (ps.currentQuality.isRawMmts) {
            liveSession.switchMainRawMmtsAudio(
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
                uiContext.getString(R.string.live_screen_audio, uiContext.getString(if (nextAudioMode == AudioMode.MAIN) R.string.live_menu_main_audio else R.string.live_menu_secondary_audio))
            )
        } else {
            onShowToast(uiContext.getString(R.string.live_screen_audio_unavailable))
        }
    }
    val toggleLiveSubtitle: () -> Unit = {
        subtitleEnabledState.value = !subtitleEnabledState.value
        onShowToast(
            String.format(
                uiContext.getString(R.string.appstrings_toast_subtitle_changed),
                if (subtitleEnabledState.value) uiContext.getString(R.string.appstrings_state_show) else uiContext.getString(R.string.appstrings_state_hide)
            )
        )
    }
    val toggleLiveSubtitleLanguage: () -> Unit = {
        val nextLanguageId = if (currentSubtitleLanguageId == 1) 2 else 1
        liveSession.setSubtitleLanguage(nextLanguageId)
        val selectedLanguage = activeSubtitleLanguages.firstOrNull { it.id == nextLanguageId }
        onShowToast(
            uiContext.getString(R.string.live_screen_subtitle_language, nextLanguageId) +
                (selectedLanguage?.let { uiContext.getString(R.string.live_screen_subtitle_language_name, it.displayName) } ?: "")
        )
    }
    val toggleLiveLCrop: () -> Unit = {
        ps.crop.isEnabled = !ps.crop.isEnabled
        if (ps.crop.isEnabled) {
            ps.crop.mode = PlayerCropMode.MENU
            onSubMenuToggle(false)
        } else {
            ps.crop.mode = PlayerCropMode.HIDDEN
            ps.crop.zoomPercent = 100f; ps.crop.xPercent = 0f; ps.crop.yPercent = 0f
            ps.crop.origin = PlayerZoomOrigin.TopRight
        }
    }
    val remoteSubtitleLanguages = remember(activeSubtitleLanguages) {
        activeSubtitleLanguages.map { HonomiRemoteSubtitleLanguage(id = it.id, displayName = it.displayName) }
    }

    val sleepTimerManager = com.beeregg2001.komorebi.media.LocalSleepTimerManager.current
    val sleepTimerState by (sleepTimerManager?.state ?: remember { kotlinx.coroutines.flow.MutableStateFlow(com.beeregg2001.komorebi.media.SleepTimerState()) }).collectAsStateWithLifecycle()
    var lastLiveProgramKey by remember { mutableStateOf<Pair<String, String?>?>(null) }
    LaunchedEffect(currentChannelItem.id, currentChannelItem.programPresent?.id) {
        val currentKey = currentChannelItem.id to currentChannelItem.programPresent?.id
        val previous = lastLiveProgramKey
        if (
            previous != null &&
            previous.first == currentKey.first &&
            previous.second != null &&
            currentKey.second != null &&
            previous.second != currentKey.second
        ) {
            sleepTimerManager?.notifyContentEnded()
        }
        lastLiveProgramKey = currentKey
    }
    val triggerLiveCapture: () -> Unit = {
        val rootView = (uiContext as? android.app.Activity)?.window?.decorView
        val surfaceView = com.beeregg2001.komorebi.util.CaptureFrameHelper.findVideoSurfaceView(rootView)
        scope.launch {
            val bytes = com.beeregg2001.komorebi.util.CaptureFrameHelper.captureJpeg(surfaceView, rootView)
            if (bytes == null) {
                onShowToast(uiContext.getString(R.string.live_screen_capture_failed))
            } else {
                liveSession.uploadCapture(bytes) { result ->
                    onShowToast(
                        if (result.isSuccess) uiContext.getString(R.string.live_screen_capture_saved)
                        else uiContext.getString(R.string.live_screen_capture_save_failed)
                    )
                }
            }
        }
    }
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
        onStop = onBackPressed,
        remoteCapabilities = RemotePlaybackCapabilities(
            cycleAudioTrack = toggleLiveAudio,
            toggleSubtitle = toggleLiveSubtitle,
            cycleSubtitleLanguage = toggleLiveSubtitleLanguage,
            toggleLCrop = toggleLiveLCrop,
            takeCapture = triggerLiveCapture,
            toggleComment = {
                isCommentEnabled = !isCommentEnabled
                onShowToast(
                    String.format(
                        uiContext.getString(R.string.appstrings_toast_comment_changed),
                        if (isCommentEnabled) uiContext.getString(R.string.appstrings_state_show) else uiContext.getString(R.string.appstrings_state_hide)
                    )
                )
            },
            toggleScreenOff = {
                if (!isScreenOff) onSubMenuToggle(false)
                isScreenOff = !isScreenOff
            },
            dispatchDataBroadcastKey = { key ->
                dataBroadcastingInput.reset()
                if (key == "data") {
                    if (!isDataBroadcastingSupported) {
                        onShowToast(uiContext.getString(R.string.live_screen_data_unavailable))
                    } else if (!isDataBroadcastingActive && !isDataBroadcastingMode && !ps.isDualDisplayMode) {
                        openLocalDataBroadcasting()
                    } else if (isDataBroadcastingActive) {
                        dispatchDataBroadcastingRemoteKey("data")
                    }
                } else if (isDataBroadcastingActive) {
                    if (key == "back") {
                        dispatchDataBroadcastingBack()
                    } else if (!isDataBroadcastingBlank) {
                        dispatchDataBroadcastingRemoteKey(key)
                    }
                }
            },
            audioMode = ps.currentAudioMode.name,
            isSubtitleEnabled = isSubtitleEnabled,
            subtitleLanguageId = currentSubtitleLanguageId,
            subtitleLanguages = remoteSubtitleLanguages,
            canChangeSpeed = false,
            isLCropEnabled = ps.crop.isEnabled,
            isCommentEnabled = isCommentEnabled,
            isScreenOff = isScreenOff,
            isDataBroadcastingAvailable = isDataBroadcastingSupported && !ps.isDualDisplayMode,
            isDataBroadcastingActive = isDataBroadcastingActive,
        ),
    )

    val commentWordCounterSetting by settingsViewModel.commentWordCounter.collectAsStateWithLifecycle()
    val commentWordCounterEnabled = commentWordCounterSetting == "ON"
    val jikkyoWordCounter = remember { com.beeregg2001.komorebi.common.JikkyoWordCounter() }

    val cancelPendingActions = {
        chasePlaybackFence.invalidate()
        chaseLookupJob?.cancel()
        chaseLookupJob = null
        isChasePlaybackResolving = false
        chasePlaybackMessage = null
        recordActionGeneration++
        isRecordActionPending = false
        recordActionMessage = null
    }

    LiveLifecycleRecoveryEffects(
        tag = TAG,
        currentChannelItem = currentChannelItem,
        ps = ps,
        liveSession = liveSession,
        channelViewModel = channelViewModel,
        mainPlayer = mainPlayer,
        isNetworkAvailable = isNetworkAvailable,
        isDeviceInteractive = isDeviceInteractive,
        isPiPMode = isPiPMode,
        isScreenOff = isScreenOff,
        onScreenOffChange = { isScreenOff = it },
        keepPlayingInBackground = currentKeepPlayingInBackground,
        powerAllowed = powerAllowed,
        lifecycleOwner = lifecycleOwner,
        commentWordCounterEnabled = commentWordCounterEnabled,
        jikkyoWordCounter = jikkyoWordCounter,
        onShowToast = onShowToast,
        onCancelPendingActions = cancelPendingActions,
        onDisposePendingActions = {
            chasePlaybackFence.invalidate()
            chaseLookupJob?.cancel()
            recordActionGeneration++
        },
    )

    LivePlaybackControlEffects(
        tag = TAG,
        currentChannelItem = currentChannelItem,
        ps = ps,
        liveSession = liveSession,
        mainPlayer = mainPlayer,
        dualPlayer = dualPlayer,
        mainError = mainError,
        mainStatus = mainStatus,
        mainDetail = mainDetail,
        dualStatus = dualStatus,
        dualDetail = dualDetail,
        isMainPlaying = isMainPlaying,
        availableSources = availableSources,
        effectiveAvailableQualities = effectiveAvailableQualities,
        isQualitiesLoaded = isQualitiesLoaded,
        currentLiveQualityStr = currentLiveQualityStr,
        streamRestartQualityKey = streamRestartQualityKey,
        dualQuality = dualQuality,
        dualQualityKey = dualQualityKey,
        allowMirakurunDual = allowMirakurunDual,
        isSourceInitialized = isSourceInitialized,
        onSourceInitializedChange = { isSourceInitialized = it },
        isTifChannel = isTifChannel,
        isPiPMode = isPiPMode,
        isDeviceInteractive = isDeviceInteractive,
        keepPlayingInBackground = currentKeepPlayingInBackground,
        hasStoppedByLifecycle = hasStoppedByLifecycle,
        powerAllowed = powerAllowed,
        lifecycleOwner = lifecycleOwner,
        isSubtitleEnabled = isSubtitleEnabled,
        lastChannelIdForSwitchHint = lastChannelIdForSwitchHint,
        onLastChannelIdForSwitchHintChange = { lastChannelIdForSwitchHint = it },
        onChannelSwitchDebouncingChange = { isChannelSwitchDebouncing = it },
        mainFocusRequester = if (mobile == null) mainFocusRequester else null,
        onChannelPlaybackCommitted = onChannelPlaybackCommitted,
        onShowToast = onShowToast,
    )

    LaunchedEffect(currentChannelItem.id, currentChannelItem.isKouhakuSimulcast) {
        liveSession.updateJikkyoProgram(currentChannelItem)
    }
    val runLiveComments = isCommentEnabled && isHeavyUiReady && ps.isPlayerPlaying &&
        !ps.isDualDisplayMode
    LiveDanmakuEffect(
        comments = liveSession.liveComments,
        sessionToken = mainSessionToken,
        enabled = runLiveComments,
        fontSizeScale = commentFontSizeScale,
        danmakuView = danmakuViewRef,
        onCommentDisplayed = { text ->
            if (commentWordCounterEnabled) jikkyoWordCounter.record(text)
        },
    )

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

    if (mobile == null) LiveOverlayAndFocusEffects(
        tag = TAG,
        currentChannelItem = currentChannelItem,
        displayFlatChannels = displayFlatChannels,
        ps = ps,
        channelViewModel = channelViewModel,
        scrollState = scrollState,
        isUiVisible = isUiVisible,
        isPiPMode = isPiPMode,
        isMiniListOpen = isMiniListOpen,
        isSubMenuOpen = isSubMenuOpen,
        isManualOverlay = isManualOverlay,
        isPinnedOverlay = isPinnedOverlay,
        onShowOverlayChange = onShowOverlayChange,
        onManualOverlayChange = onManualOverlayChange,
        onPinnedOverlayChange = onPinnedOverlayChange,
        onMiniPlayerSelectionPendingChange = { isMiniPlayerSelectionPending = it },
        onHeavyUiReadyChange = { isHeavyUiReady = it },
        mainFocusRequester = mainFocusRequester,
        subMenuFocusRequester = subMenuFocusRequester,
        isB24Channel = isB24Channel,
        b24ApiQuality = b24ApiQuality,
        preloadB24InBackground = dataBroadcastingSettings.preloadB24InBackground,
        mainPlaybackState = mainPlaybackState,
        isB24PreloadReady = isB24PreloadReady,
        onB24PreloadReadyChange = { isB24PreloadReady = it },
        isDataBroadcastingActive = isDataBroadcastingActive,
        isDataBroadcastingBlank = isDataBroadcastingBlank,
        virtualRemoteMode = dataBroadcastingSettings.virtualRemoteMode,
        dataBroadcastingInput = dataBroadcastingInput,
        onB60CaptionSubscribedChange = { isB60CaptionSubscribed = it },
    )

    var showMpeg2Warning by remember(currentChannelItem.id, ps.currentStreamSource) { mutableStateOf(false) }
    if (showMpeg2Warning) {
        val dismiss = { showMpeg2Warning = false }
        moe.huggy.honorebi.ui.input.RemoteAlertDialog(
            onDismissRequest = dismiss,
            containerColor = colors.overlay,
            titleContentColor = colors.textPrimary,
            textContentColor = colors.textSecondary,
            title = { Text(uiContext.getString(R.string.appstrings_dialog_quality_title), color = colors.textPrimary) },
            text = { Text(uiContext.getString(R.string.live_mpeg2_decoder_missing), color = colors.textSecondary) },
            confirmButton = {
                val label = uiContext.getString(R.string.appstrings_button_ok)
                if (mobile != null) {
                    androidx.compose.material3.TextButton(onClick = dismiss) { androidx.compose.material3.Text(label) }
                } else {
                    val focus = remember { FocusRequester() }
                    LaunchedEffect(Unit) { focus.safeRequestFocusWithRetry("LiveQualityWarning") }
                    Button(onClick = dismiss, modifier = Modifier.focusRequester(focus)) { Text(label) }
                }
            },
        )
    }

    val selectQuality: (StreamQuality) -> Unit = select@{
        if (ps.currentStreamSource == StreamSource.EPGSTATION && it.isRawTs && currentChannelItem.needsMpeg2Transcoding()) {
            showMpeg2Warning = true
            return@select
        }
        val switchingFromTif = isTifChannel
        if (switchingFromTif) {
            isTifChannel = false
        }
        if (ps.currentQuality != it || switchingFromTif) {
            val switchedInPlace = !switchingFromTif && ps.currentQuality.isRawMmts && it.isRawMmts &&
                liveSession.switchRawMmtsLayer(
                    quality = it,
                    mainAudio = ps.currentAudioMode == AudioMode.MAIN
                )
            if (switchedInPlace || switchingFromTif || !ps.currentQuality.isRawMmts || !it.isRawMmts) {
                ps.currentQuality = it
                if (!it.isRawMmts) liveSession.saveLiveQuality(it.value)
                if (!switchedInPlace) ps.retryKey++
                onShowToast(
                    if (switchedInPlace) {
                        uiContext.getString(R.string.live_screen_switch_to, it.label)
                    } else {
                        String.format(uiContext.getString(R.string.appstrings_toast_quality_changed), it.label)
                    }
                )
            } else {
                onShowToast(uiContext.getString(R.string.live_screen_switch_not_ready))
            }
        }
        onSubMenuToggle(false)
    }

    var playerRootOrigin by remember { mutableStateOf(Offset.Zero) }
    val remoteInput = LocalRemoteInputHost.current?.dispatcher
    Box(
        modifier = Modifier
            .fillMaxSize()
            .onGloballyPositioned { coordinates -> playerRootOrigin = coordinates.positionInRoot() }
            .background(Color.Black)
            .onKeyEvent { keyEvent ->
                if (mobile != null || isPiPMode) return@onKeyEvent false
                remoteInput?.onConfirmCancel(keyEvent.nativeKeyEvent) {
                    ps.isCenterLongPressHandled = false
                    dataBroadcastingInput.cancelConfirm()
                }
                if (isDataBroadcastingToggleKeyEvent(keyEvent)) {
                    dataBroadcastingInput.recordInputDevice(keyEvent.nativeKeyEvent.device)
                    dataBroadcastingInput.reset()
                    if (!isDataBroadcastingSupported) {
                        onShowToast(uiContext.getString(R.string.live_screen_data_unavailable))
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
                onRetryMain = { liveSession.retryMain(); mainFocusRequester.safeRequestFocus(TAG) },
                onRetryDual = { liveSession.retryDual(); mainFocusRequester.safeRequestFocus(TAG) },
                mainFocusRequester = mainFocusRequester,
                isFocusEnabled = !isPiPMode && !isMiniListOpen && !isSubMenuOpen && ps.crop.mode == PlayerCropMode.HIDDEN,
            )
        } else {
            val isDataBroadcastingLifecycleActive = isDeviceInteractive && !hasStoppedByLifecycle
            // 横画面のリモコンを除いた領域で、放送画面を先に 16:9 に収めてから映像窓を配置する。
            val useB60Viewport = mobile != null && isDataBroadcastingActive && isB60Channel
            val broadcastViewport = if (useB60Viewport) Modifier.mobileBroadcastViewport() else Modifier
            if (isDataBroadcastingLifecycleActive && isDataBroadcastingActive && isB60Channel) {
                DataBroadcastingWebViewOverlay(
                    store = liveSession.dataBroadcastingStore,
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
                        .then(broadcastViewport)
                        .alpha(if (isDataBroadcastingBlank) 0f else 1f)
                        .zIndex(1f)
                )
            } else if (isDataBroadcastingLifecycleActive && isB24Channel && (isDataBroadcastingActive || isB24PreloadReady)) {
                B24DataBroadcastingWebViewOverlay(
                    httpClient = liveSession.dataBroadcastingHttpClient,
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
                        Modifier.fillMaxSize().then(broadcastViewport)
                    } else if (plane == null) {
                        if (isB60Channel) {
                            Modifier
                                .fillMaxSize()
                                .then(broadcastViewport)
                                .b60MediaPlane(B60_INITIAL_MEDIA_PLANE)
                                .zIndex(2f)
                        } else {
                            Modifier.fillMaxSize()
                        }
                    } else if (plane.visible && plane.width > 0f && plane.height > 0f) {
                        Modifier
                            .fillMaxSize()
                            .then(broadcastViewport)
                            .b60MediaPlane(plane)
                            .zIndex(if (isB60Channel && plane.isFullScreen) 0f else 2f)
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
                        externalCommentsEnabled = isCommentEnabled, onExit = onBackPressed,
                    )
                }
            } else PlayerSurface(
                player = mainPlayer,
                resizeMode = mainResizeMode,
                modifier = mainPlayerModifier
                    .then(
                        if (mobile != null && !useB60Viewport && mainResizeMode == AspectRatioFrameLayout.RESIZE_MODE_FILL)
                            Modifier.mobileBroadcastViewport() else Modifier
                    )
                    .playerCropTransform(ps.crop)
                    .focusRequester(mainFocusRequester)
                    .focusable(!isPiPMode && !isMiniListOpen && !isSubMenuOpen && ps.crop.mode == PlayerCropMode.HIDDEN)
            )

            val isVideoVisible =
                ps.currentStreamSource != StreamSource.KONOMITV || ps.sseStatus == "ONAir"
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
                        opacity = mobileOpacity?.value ?: commentOpacity,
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
                    PlayerShellSubtitleLayer(
                        modifier = if (mobile != null) Modifier.mobileBroadcastViewport() else Modifier,
                        mode = PlayerSubtitleMode.Arib(
                            caption = mainCaptionCue.value,
                            superimpose = mainSuperimposeCue.value,
                            captionVisible = isSubtitleEnabled && !isB60CaptionSubscribed,
                            avoidanceObstacles = subtitleAvoidanceObstacles,
                            avoidanceProgressProvider = { subtitleAvoidanceProgressState.value },
                            captionModifier = Modifier.zIndex(
                                when {
                                    isDataBroadcastingActive -> 4f
                                    showOverlay || isPinnedOverlay || isMiniListOpen || isManualOverlay -> 3f
                                    else -> 0f
                                }
                            ),
                            superimposeModifier = Modifier.zIndex(if (isDataBroadcastingActive) 4f else 0f),
                        ),
                    )
                }
            }
        }

        if (mobile != null) {
            mobile.watch.LiveFeed(
                comments = liveSession.liveComments,
                token = mainSessionToken,
                channelId = currentChannelItem.id,
                onPostComment = liveSession::postLiveComment,
            )
            val edcbDirectLabel = uiContext.getString(R.string.live_menu_edcb_direct)
            val edcbTranscodeLabel = uiContext.getString(R.string.live_menu_edcb_transcode)
            val activeSourceLabel = when {
                isTifChannel -> "TIF"
                ps.currentStreamSource == StreamSource.EDCB && ps.isEdcbDirect -> edcbDirectLabel
                ps.currentStreamSource == StreamSource.EDCB && !ps.isEdcbDirect -> edcbTranscodeLabel
                ps.currentStreamSource == StreamSource.EPGSTATION -> "EPGStation"
                ps.currentStreamSource == StreamSource.MIRAKURUN -> "Mirakurun"
                else -> "KonomiTV"
            }
            val mobileSourceOptions = buildList {
                if (hasTifSource) {
                    add(moe.huggy.honorebi.ui.mobile.MobileSettingsOption("tif", "TIF", selected = isTifChannel) {
                        isTifChannel = true
                    })
                }
                if (availableSources.contains(StreamSource.KONOMITV)) {
                    add(moe.huggy.honorebi.ui.mobile.MobileSettingsOption("konomitv", "KonomiTV", selected = !isTifChannel && ps.currentStreamSource == StreamSource.KONOMITV) {
                        isTifChannel = false
                        ps.currentStreamSource = StreamSource.KONOMITV
                        ps.isEdcbDirect = false
                    })
                }
                if (availableSources.contains(StreamSource.EDCB)) {
                    if (mainBackendType == "EDCB") {
                        add(moe.huggy.honorebi.ui.mobile.MobileSettingsOption("edcb_transcode", edcbTranscodeLabel, selected = !isTifChannel && ps.currentStreamSource == StreamSource.EDCB && !ps.isEdcbDirect) {
                            isTifChannel = false
                            ps.currentStreamSource = StreamSource.EDCB
                            ps.isEdcbDirect = false
                        })
                    }
                    add(moe.huggy.honorebi.ui.mobile.MobileSettingsOption("edcb_direct", edcbDirectLabel, selected = !isTifChannel && ps.currentStreamSource == StreamSource.EDCB && ps.isEdcbDirect) {
                        isTifChannel = false
                        ps.currentStreamSource = StreamSource.EDCB
                        ps.isEdcbDirect = true
                    })
                }
                if (availableSources.contains(StreamSource.EPGSTATION)) {
                    add(moe.huggy.honorebi.ui.mobile.MobileSettingsOption("epgstation", "EPGStation", selected = !isTifChannel && ps.currentStreamSource == StreamSource.EPGSTATION) {
                        isTifChannel = false
                        ps.currentStreamSource = StreamSource.EPGSTATION
                        ps.isEdcbDirect = false
                    })
                }
                if (availableSources.contains(StreamSource.MIRAKURUN)) {
                    add(moe.huggy.honorebi.ui.mobile.MobileSettingsOption("mirakurun", "Mirakurun", selected = !isTifChannel && ps.currentStreamSource == StreamSource.MIRAKURUN) {
                        isTifChannel = false
                        ps.currentStreamSource = StreamSource.MIRAKURUN
                        ps.isEdcbDirect = false
                    })
                }
            }
            val mobileSubtitleOptions = activeSubtitleLanguages.map { lang ->
                moe.huggy.honorebi.ui.mobile.MobileSettingsOption(
                    id = "sub_${lang.id}",
                    label = uiContext.getString(R.string.live_menu_subtitle_language_value, lang.id, lang.displayName),
                    selected = lang.id == currentSubtitleLanguageId,
                    onSelect = {
                        liveSession.setSubtitleLanguage(lang.id)
                        subtitleEnabledState.value = true
                    },
                )
            }
            val currentSubLang = activeSubtitleLanguages.firstOrNull { it.id == currentSubtitleLanguageId } ?: activeSubtitleLanguages.firstOrNull()
            val showHdrOption = isHdrToSdrToneMappingSupported && isHlgContent
            val isMobileSignalVisible = !isPiPMode && !mobile.mini && !mobile.osPip && ps.isSignalInfoVisible && ps.playerError == null
            LiveSignalInfoPollingEffect(
                liveSession = liveSession,
                isSignalInfoOverlayVisible = isMobileSignalVisible,
            )
            androidx.compose.animation.AnimatedVisibility(
                visible = isMobileSignalVisible,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier.zIndex(7f),
            ) {
                val signalInfo by liveSession.mainSignalInfo.collectAsStateWithLifecycle()
                SignalInfoOverlay(signalInfo)
            }
            moe.huggy.honorebi.ui.mobile.MobilePlayerControls(
                mode = mobile,
                player = mainPlayer,
                title = currentChannelItem.programPresent?.title ?: currentChannelItem.name,
                logo = sharedCurrentLogoUrl,
                goLive = {
                    val player = mainPlayer
                    if (player != null && player.isCurrentMediaItemLive && player.isCurrentMediaItemSeekable) {
                        player.seekToDefaultPosition()
                        player.play()
                    } else {
                        // Direct broadcast streams have no seek window. Reopen the current live edge.
                        liveSession.retryMain()
                    }
                },
                audio = ps.currentAudioMode,
                toggleAudio = toggleLiveAudio,
                buffering = mainPlayer == null || mainPlaybackState == Player.STATE_BUFFERING,
                failure = mainError,
                retry = { liveSession.retry(); ps.retry() },
                qualities = effectiveAvailableQualities,
                quality = ps.currentQuality,
                selectQuality = selectQuality,
                subtitles = isSubtitleEnabled,
                toggleSubtitles = toggleLiveSubtitle,
                comments = isCommentEnabled,
                toggleComments = { isCommentEnabled = !isCommentEnabled },
                settings = moe.huggy.honorebi.ui.mobile.MobilePlayerSettingsConfig(
                    commentOpacity = mobileOpacity,
                    subtitleOptions = mobileSubtitleOptions,
                    currentSubtitleLabel = currentSubLang?.displayName,
                    sourceOptions = mobileSourceOptions,
                    currentSourceLabel = activeSourceLabel,
                    crop = ps.crop,
                    hdrModeLabel = if (showHdrOption) {
                        uiContext.getString(if (hdrRenderMode == "SDR_TONE_MAP") R.string.live_menu_sdr_conversion else R.string.live_menu_hlg_original)
                    } else null,
                    hdrActive = showHdrOption && hdrRenderMode == "SDR_TONE_MAP",
                    onHdrToggle = if (showHdrOption) ({
                        val nextMode = if (hdrRenderMode == "SDR_TONE_MAP") "ORIGINAL" else "SDR_TONE_MAP"
                        liveSession.setHdrRenderMode(nextMode)
                        onShowToast(
                            if (nextMode == "SDR_TONE_MAP") uiContext.getString(R.string.live_screen_hdr_checking)
                            else uiContext.getString(R.string.live_screen_hdr_hlg)
                        )
                    }) else null,
                    onCapture = triggerLiveCapture,
                    onPiP = onPiPRequested,
                    sleepTimerLabel = sleepTimerState.formatLabel(uiContext),
                    onSleepTimer = sleepTimerManager?.let { manager ->
                        {
                            val next = manager.cyclePreset()
                            val label = next.formatLabel(uiContext)
                            onShowToast(
                                if (label != null) uiContext.getString(R.string.player_sleep_timer_set_toast, label)
                                else uiContext.getString(R.string.player_sleep_timer_cancelled_toast)
                            )
                        }
                    },
                    signalInfoVisible = ps.isSignalInfoVisible,
                    onSignalInfoToggle = { ps.isSignalInfoVisible = !ps.isSignalInfoVisible },
                    dataBroadcastingAvailable = isDataBroadcastingSupported,
                    dataBroadcastingActive = isDataBroadcastingActive && !isDataBroadcastingBlank,
                    onDataBroadcastingToggle = if (isDataBroadcastingSupported) ({ openLocalDataBroadcasting() }) else null,
                    onDataBroadcastingKey = if (isDataBroadcastingSupported) ({ key ->
                        dataBroadcastingInput.reset()
                        if (key == "data") {
                            if (!isDataBroadcastingActive && !isDataBroadcastingMode && !ps.isDualDisplayMode) {
                                openLocalDataBroadcasting()
                            } else if (isDataBroadcastingActive) {
                                dispatchDataBroadcastingRemoteKey("data")
                            }
                        } else if (isDataBroadcastingActive) {
                            if (key == "back") {
                                dispatchDataBroadcastingBack()
                            } else if (!isDataBroadcastingBlank) {
                                dispatchDataBroadcastingRemoteKey(key)
                            }
                        }
                    }) else null,
                    isRecording = isRecording,
                    isRecordSubmitting = isRecordActionSubmitting || isRecordActionPending,
                    onRecordToggle = {
                        if (!isRecordActionPending && !reserveViewModel.isSingleReservationSubmitting.value) {
                            chasePlaybackMessage = null
                            if (isRecording && activeReserve == null) {
                                onShowToast(uiContext.getString(R.string.live_screen_recording_external))
                            } else {
                                val presentProgramId = currentChannelItem.programPresent?.id
                                if (!isRecording && presentProgramId == null) {
                                    onShowToast(uiContext.getString(R.string.live_screen_program_unavailable))
                                } else {
                                    val requestGeneration = ++recordActionGeneration
                                    val requestedChannelId = currentChannelItem.id
                                    isRecordActionPending = true
                                    fun handleResult(result: SingleReservationResult) {
                                        if (requestGeneration != recordActionGeneration || requestedChannelId != latestCurrentChannelId) return
                                        isRecordActionPending = false
                                        val msg = when (result) {
                                            SingleReservationResult.Success ->
                                                if (isRecording) uiContext.getString(R.string.live_screen_reservation_cancelled)
                                                else uiContext.getString(R.string.live_screen_reservation_added)
                                            is SingleReservationResult.Failure -> "${result.failure.message} [${result.failure.code}]"
                                            SingleReservationResult.AlreadySubmitting -> uiContext.getString(R.string.live_screen_reservation_processing)
                                        }
                                        onShowToast(msg)
                                    }
                                    if (isRecording) reserveViewModel.deleteReservation(activeReserve!!.id, ::handleResult)
                                    else reserveViewModel.addReserve(presentProgramId!!, ::handleResult)
                                }
                            }
                        }
                    },
                    canChasePlayback = currentRecordingProgram != null && !isChasePlaybackResolving,
                    isChaseResolving = isChasePlaybackResolving,
                    onChasePlayback = {
                        if (!isChasePlaybackResolving) {
                            val request = chasePlaybackFence.begin(currentChannelItem.id)
                            isChasePlaybackResolving = true
                            chaseLookupJob = scope.launch {
                                try {
                                    val result = currentRecordingProgram?.let(ChaseRecordingLookupResult::Found)
                                        ?: recordViewModel.fetchCurrentRecordingForChannel(currentChannelItem)
                                    if (!chasePlaybackFence.isCurrent(request, latestCurrentChannelId)) return@launch
                                    when (result) {
                                        is ChaseRecordingLookupResult.Found -> onChasePlaybackSelect(result.program)
                                        ChaseRecordingLookupResult.Unavailable -> onShowToast(uiContext.getString(R.string.live_screen_recording_unavailable))
                                        is ChaseRecordingLookupResult.Failure -> onShowToast("${result.failure.message} [${result.failure.code}]")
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
                ),
            )
            return@Box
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
                        awaitNextFrame()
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
                statusLoadingText = uiContext.getString(R.string.appstrings_status_loading),
                decodingText = uiContext.getString(R.string.live_screen_decoding),
                waitingText = uiContext.getString(R.string.live_screen_waiting),
            )
        }

        androidx.compose.animation.AnimatedVisibility(
            visible = !isTifChannel && !isPiPMode && !ps.isDualDisplayMode && ps.playerError == null &&
                (mainLoadingPresentation.isVisible || isChannelSwitchDebouncing),
            enter = fadeIn(),
            exit = fadeOut(),
        ) {
            PlaybackLoadingNotice(
                message = if (isChannelSwitchDebouncing) currentChannelItem.name else mainLoadingPresentation.message,
                loading = !isChannelSwitchDebouncing,
            )
        }

        val isSignalInfoOverlayVisible =
            !isPiPMode && !ps.isDualDisplayMode && ps.isSignalInfoVisible && ps.playerError == null && !isUiVisible
        LiveSignalInfoPollingEffect(
            liveSession = liveSession,
            isSignalInfoOverlayVisible = isSignalInfoOverlayVisible,
        )
        androidx.compose.animation.AnimatedVisibility(
            visible = isSignalInfoOverlayVisible,
            enter = fadeIn(),
            exit = fadeOut()
        ) {
            val signalInfo by liveSession.mainSignalInfo.collectAsStateWithLifecycle()
            SignalInfoOverlay(signalInfo)
        }

        val isStatusOverlayVisible = !isPiPMode && !ps.isDualDisplayMode && ps.playerError == null &&
            (isPinnedOverlay || (showOverlay && !isManualOverlay)) &&
            !isMiniListOpen && !isSubMenuOpen && ps.crop.mode == PlayerCropMode.HIDDEN
        androidx.compose.animation.AnimatedVisibility(
            visible = isStatusOverlayVisible,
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

        if (showLiveProgramTransitionTitle &&
            !isPiPMode && !ps.isDualDisplayMode && ps.playerError == null &&
            !showOverlay && !isManualOverlay && !isMiniListOpen && !isSubMenuOpen &&
            ps.crop.mode == PlayerCropMode.HIDDEN
        ) {
            LiveProgramTransitionHost(
                channel = currentChannelItem,
                timeFormatSetting = timeFormat,
                clockVisible = isStatusOverlayVisible,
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
                    ?: uiContext.getString(R.string.appstrings_program_info_none),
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
                        scope.launch {
                            awaitNextFrame()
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
                                onShowToast(uiContext.getString(R.string.live_screen_switched_konomi))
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
                                onShowToast(uiContext.getString(R.string.live_screen_restored_source))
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
                        chasePlaybackMessage = uiContext.getString(R.string.live_screen_checking)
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
                                        chasePlaybackMessage = uiContext.getString(R.string.live_screen_recording_unavailable)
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
                        recordActionMessage = uiContext.getString(R.string.live_screen_recording_external)
                        return@LiveTopSubMenuUI
                    }
                    val presentProgramId = currentChannelItem.programPresent?.id
                    if (!isRecording && presentProgramId == null) {
                        recordActionMessage = uiContext.getString(R.string.live_screen_program_unavailable)
                        return@LiveTopSubMenuUI
                    }
                    val requestGeneration = ++recordActionGeneration
                    val requestedChannelId = currentChannelItem.id
                    isRecordActionPending = true
                    recordActionMessage = uiContext.getString(R.string.live_screen_reservation_processing)
                    fun handleResult(result: SingleReservationResult) {
                        if (requestGeneration != recordActionGeneration ||
                            requestedChannelId != latestCurrentChannelId
                        ) return
                        isRecordActionPending = false
                        recordActionMessage = when (result) {
                            SingleReservationResult.Success ->
                                if (isRecording) uiContext.getString(R.string.live_screen_reservation_cancelled) else uiContext.getString(R.string.live_screen_reservation_added)
                            is SingleReservationResult.Failure ->
                                "${result.failure.message} [${result.failure.code}]"
                            SingleReservationResult.AlreadySubmitting -> uiContext.getString(R.string.live_screen_reservation_processing)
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
                    liveSession.setHdrRenderMode(nextMode)
                    onShowToast(
                        if (nextMode == "SDR_TONE_MAP") {
                            uiContext.getString(R.string.live_screen_hdr_checking)
                        } else {
                            uiContext.getString(R.string.live_screen_hdr_hlg)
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
                onCaptureClick = triggerLiveCapture,
                sleepTimerLabel = sleepTimerState.formatLabel(uiContext),
                onSleepTimerClick = sleepTimerManager?.let { manager ->
                    {
                        val next = manager.cyclePreset()
                        val label = next.formatLabel(uiContext)
                        onShowToast(
                            if (label != null) uiContext.getString(R.string.player_sleep_timer_set_toast, label)
                            else uiContext.getString(R.string.player_sleep_timer_cancelled_toast)
                        )
                    }
                },
                onSourceSelect = { source, isDirect ->
                    isTifChannel = false
                    ps.currentStreamSource = source
                    ps.isEdcbDirect = isDirect
                    onSubMenuToggle(false)
                },
                onAudioToggle = toggleLiveAudio,
                onSubtitleToggle = toggleLiveSubtitle,
                onSubtitleLanguageToggle = toggleLiveSubtitleLanguage,
                onQualitySelect = selectQuality,
                onCommentToggle = {
                    isCommentEnabled = !isCommentEnabled
                    onShowToast(
                        String.format(
                            uiContext.getString(R.string.appstrings_toast_comment_changed),
                            if (isCommentEnabled) uiContext.getString(R.string.appstrings_state_show) else uiContext.getString(R.string.appstrings_state_hide)
                        )
                    )
                },
                onLCropToggle = toggleLiveLCrop,
                onCloseMenu = {
                    onSubMenuToggle(false)
                },
                onPiPRequested = onPiPRequested,
                onScreenOff = {
                    onSubMenuToggle(false)
                    isScreenOff = true
                },
            )
        }

        if (isScreenOff && !isPiPMode) {
            com.beeregg2001.komorebi.ui.player.PlayerScreenOffOverlay(
                onDismiss = { isScreenOff = false },
            )
        }

        SharedDataBroadcastingVirtualRemoteHost(
            visible = mobile == null &&
                !isPiPMode &&
                !ps.isDualDisplayMode &&
                isDataBroadcastingActive &&
                !isDataBroadcastingBlank &&
                dataBroadcastingInput.isVirtualRemoteVisible,
            inputState = dataBroadcastingInput,
            onBack = dispatchDataBroadcastingBack,
            onBlank = { dispatchDataBroadcastingRemoteKey("data") },
            onColorKey = dispatchDataBroadcastingColorKey,
            onRemoteKey = dispatchDataBroadcastingRemoteKey,
        )

        if (!isPiPMode && !ps.isDualDisplayMode && ps.playerError != null) {
            LiveErrorDialog(
                ps.playerError!!,
                { liveSession.retry(); ps.retry() },
                onBackPressed,
                onCheckCapabilities = if (mainErrorIsCapabilityRelated) onCheckDeviceCapabilities else null
            )
        }
    }
}
