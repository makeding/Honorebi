@file:OptIn(ExperimentalComposeUiApi::class, ExperimentalTvMaterial3Api::class)

package com.beeregg2001.komorebi.ui.video.player


import androidx.compose.ui.res.stringResource
import com.beeregg2001.komorebi.R

import android.view.KeyEvent
import androidx.activity.compose.BackHandler
import com.beeregg2001.komorebi.common.safeRequestFocusWithRetry
import androidx.compose.animation.AnimatedContent
import android.content.Intent
import android.provider.Settings
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalAnimationApi
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.focus.*
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.*
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.*
import coil.compose.AsyncImage
import coil.request.ImageRequest
import androidx.compose.ui.platform.LocalContext
import com.beeregg2001.komorebi.common.LocalSpoilerBlurEnabled
import com.beeregg2001.komorebi.common.UrlBuilder
import com.beeregg2001.komorebi.common.maskSpoilerTitle
import com.beeregg2001.komorebi.data.model.AudioMode
import com.beeregg2001.komorebi.data.model.CmSkipMode
import com.beeregg2001.komorebi.data.model.Channel
import com.beeregg2001.komorebi.data.model.decorateLiveProgramTitle
import com.beeregg2001.komorebi.ui.components.PaidProgramBadge
import com.beeregg2001.komorebi.data.model.RecordedProgram
import kotlinx.coroutines.delay
import com.beeregg2001.komorebi.data.model.StreamQuality
import com.beeregg2001.komorebi.ui.components.recordedThumbnailModel
import com.beeregg2001.komorebi.media.playback.HdrToneMapping
import com.beeregg2001.komorebi.ui.player.PlaybackMediaInfo
import com.beeregg2001.komorebi.ui.player.PlaybackUiCapabilities
import com.beeregg2001.komorebi.ui.player.PlayerAudioTile
import com.beeregg2001.komorebi.ui.player.PlayerCaptureTile
import com.beeregg2001.komorebi.ui.player.PlayerCommentTile
import com.beeregg2001.komorebi.ui.player.PlayerLCropTile
import com.beeregg2001.komorebi.ui.player.PlayerMenuTile
import com.beeregg2001.komorebi.ui.player.PlayerPiPTile
import com.beeregg2001.komorebi.ui.player.PlayerScreenOffTile
import com.beeregg2001.komorebi.ui.player.PlayerSleepTimerTile
import com.beeregg2001.komorebi.ui.player.PlayerSubtitleLanguageTile
import com.beeregg2001.komorebi.ui.player.PlayerSubtitleTile
import com.beeregg2001.komorebi.ui.player.PlayerSubMenuAutoDismissMs
import com.beeregg2001.komorebi.ui.player.RecordedPlayerMenuTileStyle
import com.beeregg2001.komorebi.ui.player.PlayerSubMenuContainer
import com.beeregg2001.komorebi.media.subtitle.NativeCaptionLanguage
import com.beeregg2001.komorebi.ui.theme.KomorebiTheme

data class QuickSwitchEpisodeItem(
    val id: String,
    val title: String,
    val subtitle: String = "",
    val thumbnailUrl: String? = null,
    val thumbnailHeaders: Map<String, String> = emptyMap(),
    val isCurrent: Boolean = false,
    val onSelect: () -> Unit,
)

data class QuickSwitchSection(
    val title: String,
    val items: List<QuickSwitchEpisodeItem>,
)

@Composable
fun VideoTopSubMenuUI(
    mediaInfo: PlaybackMediaInfo,
    currentProgram: RecordedProgram?,
    seriesPrograms: List<RecordedProgram>,
    quickPrograms: List<RecordedProgram>,
    animeChannels: List<Channel> = emptyList(),
    quickSwitchSections: List<QuickSwitchSection> = emptyList(),
    quickSelectionSubtitle: String = stringResource(R.string.video_quick_selection),
    backendType: String,
    konomiIp: String,
    konomiPort: String,
    currentAudioMode: AudioMode,
    currentSpeed: Float,
    isSubtitleEnabled: Boolean,
    subtitleLanguages: List<NativeCaptionLanguage>,
    currentSubtitleLanguageId: Int,
    currentQuality: StreamQuality,
    isCommentEnabled: Boolean,
    isLCropEnabled: Boolean,
    cmSkipMode: CmSkipMode,
    hdrRenderMode: String,
    isHdrRenderModeSupported: Boolean,
    isDataBroadcastingAvailable: Boolean,
    isDataBroadcastingActive: Boolean,
    availableQualities: List<StreamQuality>,
    focusRequester: FocusRequester,
    onAudioToggle: () -> Unit,
    onSpeedToggle: () -> Unit,
    onProgramInfo: () -> Unit,
    onSubtitleToggle: () -> Unit,
    onSubtitleLanguageToggle: () -> Unit,
    onQualitySelect: (StreamQuality) -> Unit,
    onCommentToggle: () -> Unit,
    onLCropToggle: () -> Unit,
    onCmSkipModeToggle: () -> Unit,
    onHdrRenderModeToggle: () -> Unit,
    onDataBroadcastingToggle: () -> Unit,
    onVideoSelect: (RecordedProgram) -> Unit,
    onChannelSelect: (Channel) -> Unit = {},
    canOpenKeyframeGrid: Boolean = false,
    subtitleSummary: String? = null,
    onSubtitleSettingsClick: (() -> Unit)? = null,
    onKeyframeGridToggle: () -> Unit = {},
    openQuickVideosInitially: Boolean = false,
    isVisible: Boolean = true,
    onCloseMenu: () -> Unit,
    onPiPRequested: () -> Unit = {},
    onScreenOff: () -> Unit = {},
    onCaptureClick: (() -> Unit)? = null,
    sleepTimerLabel: String? = null,
    onSleepTimerClick: (() -> Unit)? = null,
    capabilities: PlaybackUiCapabilities = PlaybackUiCapabilities.Recorded,
) {
    val colors = KomorebiTheme.colors
    val context = androidx.compose.ui.platform.LocalContext.current
    val displaySettingsIntent = remember(context) {
        Intent(Settings.ACTION_DISPLAY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK).takeIf {
            context.packageManager.resolveActivity(it, 0) != null
        }
    }
    val soundSettingsIntent = remember(context) {
        Intent(Settings.ACTION_SOUND_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK).takeIf {
            context.packageManager.resolveActivity(it, 0) != null
        }
    }
    var selectedCategory by remember(mediaInfo.stableId) {
        mutableStateOf(if (openQuickVideosInitially && capabilities.quickSelection) SubMenuCategory.QUICK_VIDEOS else null)
    }
    val quickVideoButtonRequester = remember { FocusRequester() }
    val qualityButtonRequester = remember { FocusRequester() }
    val qualityListRequester = remember { FocusRequester() }
    val quickVideoListRequester = remember { FocusRequester() }
    val showHdrTile = capabilities.hdr && isHdrRenderModeSupported
    val quickSelectionEnabled = capabilities.quickSelection &&
        (seriesPrograms.isNotEmpty() || quickPrograms.isNotEmpty() || animeChannels.isNotEmpty() || quickSwitchSections.isNotEmpty())
    val thumbnailEnabled = capabilities.thumbnailGrid && canOpenKeyframeGrid
    val audioEnabled = capabilities.audio
    val programInfoEnabled = capabilities.programInfo
    val qualityEnabled = capabilities.quality && availableQualities.isNotEmpty()
    val speedEnabled = capabilities.speed
    val subtitlesEnabled = capabilities.subtitles
    val cropEnabled = capabilities.crop
    val cmSkipEnabled = capabilities.cmSkip
    val commentsEnabled = capabilities.comments
    val dataBroadcastingEnabled = capabilities.dataBroadcasting && isDataBroadcastingAvailable
    val initialFocusTile = when {
        programInfoEnabled -> "programInfo"
        quickSelectionEnabled -> "quickSelection"
        thumbnailEnabled -> "thumbnail"
        audioEnabled -> "audio"
        qualityEnabled -> "quality"
        speedEnabled -> "speed"
        subtitlesEnabled -> "subtitles"
        cropEnabled -> "crop"
        cmSkipEnabled -> "cmSkip"
        commentsEnabled -> "comments"
        showHdrTile -> "hdr"
        dataBroadcastingEnabled -> "dataBroadcasting"
        else -> "programInfo"
    }
    var hdrTileFocused by remember { mutableStateOf(false) }
    val restoreFocusAfterHdrRemoval = !showHdrTile && hdrTileFocused
    LaunchedEffect(showHdrTile) {
        if (restoreFocusAfterHdrRemoval) {
            withFrameNanos { }
            focusRequester.safeRequestFocusWithRetry("VideoPlayerSubMenu")
            hdrTileFocused = false
        }
    }
    val currentSubtitleLanguage = subtitleLanguages.firstOrNull {
        it.id == currentSubtitleLanguageId
    } ?: subtitleLanguages.firstOrNull()

    var pendingReturnCategory by remember { mutableStateOf<SubMenuCategory?>(null) }
    var interactionTick by remember { mutableIntStateOf(0) }
    val currentOnCloseMenu by rememberUpdatedState(onCloseMenu)

    LaunchedEffect(isVisible, interactionTick, selectedCategory) {
        if (!isVisible) return@LaunchedEffect
        delay(PlayerSubMenuAutoDismissMs)
        currentOnCloseMenu()
    }

    val handleBack = {
        if (selectedCategory != null) {
            pendingReturnCategory = selectedCategory
            selectedCategory = null
        } else {
            onCloseMenu()
        }
    }

    BackHandler(enabled = isVisible) {
        handleBack()
    }

    LaunchedEffect(isVisible, openQuickVideosInitially) {
        if (!isVisible) return@LaunchedEffect
        pendingReturnCategory = null
        selectedCategory = if (openQuickVideosInitially && capabilities.quickSelection) SubMenuCategory.QUICK_VIDEOS else null
    }

    LaunchedEffect(isVisible, selectedCategory) {
        if (!isVisible) return@LaunchedEffect
        withFrameNanos { }
        when (selectedCategory) {
            SubMenuCategory.QUALITY -> {
                qualityListRequester.safeRequestFocusWithRetry(
                    tag = "VideoPlayerSubMenu",
                    maxRetries = 8,
                    delayMillis = 80L,
                    isCurrent = { isVisible && selectedCategory == SubMenuCategory.QUALITY }
                )
            }
            SubMenuCategory.QUICK_VIDEOS -> {
                quickVideoListRequester.safeRequestFocusWithRetry(
                    tag = "VideoPlayerSubMenu",
                    maxRetries = 8,
                    delayMillis = 80L,
                    isCurrent = { isVisible && selectedCategory == SubMenuCategory.QUICK_VIDEOS }
                )
            }
            null -> {
                val targetRequester = when (pendingReturnCategory) {
                    SubMenuCategory.QUICK_VIDEOS -> quickVideoButtonRequester
                    SubMenuCategory.QUALITY -> qualityButtonRequester
                    else -> focusRequester
                }
                pendingReturnCategory = null
                targetRequester.safeRequestFocusWithRetry(
                    tag = "VideoPlayerSubMenu",
                    maxRetries = 8,
                    delayMillis = 80L,
                    isCurrent = { isVisible && selectedCategory == null }
                )
            }
            else -> Unit
        }
    }

    PlayerSubMenuContainer(
        modifier = Modifier
            .graphicsLayer {
                alpha = if (isVisible) 1f else 0f
                translationY = if (isVisible) 0f else -80f
            }
            .focusProperties { canFocus = isVisible }
            .onPreviewKeyEvent { keyEvent ->
                if (isVisible && keyEvent.type == KeyEventType.KeyDown) {
                    interactionTick++
                }
                if (keyEvent.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_BACK ||
                    keyEvent.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_ESCAPE
                ) {
                    if (keyEvent.type == KeyEventType.KeyDown) {
                        handleBack()
                    }
                    true
                } else {
                    false
                }
            }
            .onKeyEvent { keyEvent ->
                when {
                    keyEvent.type == KeyEventType.KeyDown &&
                            keyEvent.key == Key.DirectionUp &&
                            selectedCategory == null && quickSelectionEnabled -> {
                        selectedCategory = SubMenuCategory.QUICK_VIDEOS
                        true
                    }

                    keyEvent.type == KeyEventType.KeyDown &&
                            keyEvent.key == Key.DirectionUp &&
                            selectedCategory == SubMenuCategory.QUICK_VIDEOS && quickSelectionEnabled -> {
                        onCloseMenu()
                        true
                    }

                    else -> false
                }
            }
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterHorizontally),
                modifier = Modifier
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 32.dp, vertical = 8.dp)
            ) {
                VideoMenuTileItem(
                    title = stringResource(R.string.video_library_8febc4fd7fac),
                    icon = Icons.Default.Tv,
                    subtitle = quickSelectionSubtitle,
                    onClick = {
                        if (quickSelectionEnabled) {
                            selectedCategory = if (selectedCategory == SubMenuCategory.QUICK_VIDEOS) {
                                null
                            } else {
                                SubMenuCategory.QUICK_VIDEOS
                            }
                        }
                    },
                    modifier = Modifier
                        .focusRequester(quickVideoButtonRequester)
                        .then(if (initialFocusTile == "quickSelection") Modifier.focusRequester(focusRequester) else Modifier)
                        .focusProperties {
                            if (selectedCategory != SubMenuCategory.QUICK_VIDEOS) down =
                                FocusRequester.Cancel
                        },
                    contentColor = colors.textPrimary,
                    enabled = quickSelectionEnabled
                )
                VideoMenuTileItem(
                    title = stringResource(R.string.video_library_312ba97925f4),
                    icon = Icons.Default.GridView,
                    subtitle = stringResource(if (thumbnailEnabled) R.string.video_list else R.string.video_not_generated),
                    onClick = onKeyframeGridToggle,
                    modifier = Modifier
                        .then(if (initialFocusTile == "thumbnail") Modifier.focusRequester(focusRequester) else Modifier)
                        .focusProperties { down = FocusRequester.Cancel },
                    contentColor = if (thumbnailEnabled) colors.textPrimary else colors.textSecondary,
                    enabled = thumbnailEnabled
                )
                PlayerAudioTile(
                    subtitle = stringResource(if (currentAudioMode == AudioMode.MAIN) R.string.video_audio_main else R.string.video_audio_sub),
                    onClick = onAudioToggle,
                    style = RecordedPlayerMenuTileStyle,
                    modifier = Modifier
                        .then(if (initialFocusTile == "audio") Modifier.focusRequester(focusRequester) else Modifier)
                        .focusProperties { down = FocusRequester.Cancel },
                    enabled = audioEnabled,
                )
                VideoMenuTileItem(
                    title = stringResource(R.string.video_library_a995ac40414f),
                    icon = Icons.Default.Info,
                    subtitle = stringResource(R.string.video_library_30a245c090ed),
                    onClick = onProgramInfo,
                    modifier = Modifier
                        .then(if (initialFocusTile == "programInfo") Modifier.focusRequester(focusRequester) else Modifier)
                        .focusProperties { down = FocusRequester.Cancel },
                    contentColor = if (programInfoEnabled) colors.textPrimary else colors.textSecondary,
                    enabled = programInfoEnabled
                )
                VideoMenuTileItem(
                    title = stringResource(R.string.video_library_97074acc36cd),
                    icon = Icons.Default.HighQuality,
                    subtitle = currentQuality.label,
                    onClick = {
                        if (qualityEnabled) {
                            selectedCategory =
                                if (selectedCategory == SubMenuCategory.QUALITY) null else SubMenuCategory.QUALITY
                        }
                    },
                    modifier = Modifier
                        .focusRequester(qualityButtonRequester)
                        .then(if (initialFocusTile == "quality") Modifier.focusRequester(focusRequester) else Modifier)
                        .focusProperties {
                            if (selectedCategory != SubMenuCategory.QUALITY) down =
                                FocusRequester.Cancel
                        },
                    contentColor = colors.textPrimary,
                    enabled = qualityEnabled
                )
                VideoMenuTileItem(
                    title = stringResource(R.string.video_library_189ce6ccef55),
                    icon = Icons.Default.Speed,
                    subtitle = "${currentSpeed}x",
                    onClick = onSpeedToggle,
                    modifier = Modifier
                        .then(if (initialFocusTile == "speed") Modifier.focusRequester(focusRequester) else Modifier)
                        .focusProperties { down = FocusRequester.Cancel },
                    contentColor = colors.textPrimary,
                    enabled = speedEnabled
                )
                PlayerSubtitleTile(
                    subtitle = subtitleSummary ?: stringResource(if (isSubtitleEnabled) R.string.video_visible else R.string.video_hidden),
                    onClick = onSubtitleSettingsClick ?: onSubtitleToggle,
                    style = RecordedPlayerMenuTileStyle,
                    modifier = Modifier
                        .then(if (initialFocusTile == "subtitles") Modifier.focusRequester(focusRequester) else Modifier)
                        .focusProperties { down = FocusRequester.Cancel },
                    enabled = subtitlesEnabled,
                )
                if (onSubtitleSettingsClick == null && subtitleLanguages.size > 1 && currentSubtitleLanguage != null) {
                    PlayerSubtitleLanguageTile(
                        subtitle = stringResource(R.string.video_subtitle_language, currentSubtitleLanguage.id, currentSubtitleLanguage.displayName),
                        onClick = onSubtitleLanguageToggle,
                        style = RecordedPlayerMenuTileStyle,
                        modifier = Modifier.focusProperties { down = FocusRequester.Cancel },
                        enabled = capabilities.subtitles && capabilities.subtitleLanguage,
                    )
                }
                PlayerLCropTile(
                    enabledState = isLCropEnabled,
                    onClick = onLCropToggle,
                    style = RecordedPlayerMenuTileStyle,
                    modifier = Modifier
                        .then(if (initialFocusTile == "crop") Modifier.focusRequester(focusRequester) else Modifier)
                        .focusProperties { down = FocusRequester.Cancel },
                    enabled = cropEnabled,
                )

                VideoMenuTileItem(
                    title = stringResource(R.string.video_library_f0881e3f0752),
                    icon = Icons.Default.FastForward,
                    subtitle = stringResource(cmSkipMode.displayLabel),
                    onClick = onCmSkipModeToggle,
                    modifier = Modifier
                        .then(if (initialFocusTile == "cmSkip") Modifier.focusRequester(focusRequester) else Modifier)
                        .focusProperties { down = FocusRequester.Cancel },
                    contentColor = if (cmSkipMode != CmSkipMode.OFF) colors.accent else colors.textPrimary,
                    enabled = cmSkipEnabled
                )

                PlayerCommentTile(
                    isCommentEnabled = isCommentEnabled,
                    onClick = onCommentToggle,
                    style = RecordedPlayerMenuTileStyle,
                    modifier = Modifier
                        .then(if (initialFocusTile == "comments") Modifier.focusRequester(focusRequester) else Modifier)
                        .focusProperties { down = FocusRequester.Cancel },
                    enabled = commentsEnabled,
                )
                if (showHdrTile) {
                    VideoMenuTileItem(
                        title = stringResource(R.string.video_library_02d7b8c85cc9),
                        icon = Icons.Default.HighQuality,
                        subtitle = if (hdrRenderMode == HdrToneMapping.RENDER_MODE_SDR) {
                            stringResource(R.string.video_sdr_conversion)
                        } else {
                            stringResource(R.string.video_hlg_unchanged)
                        },
                        onClick = onHdrRenderModeToggle,
                        modifier = Modifier
                            .then(if (initialFocusTile == "hdr") Modifier.focusRequester(focusRequester) else Modifier)
                            .onFocusChanged { if (showHdrTile) hdrTileFocused = it.isFocused }
                            .focusProperties { down = FocusRequester.Cancel },
                        contentColor = if (capabilities.hdr && isHdrRenderModeSupported && hdrRenderMode == HdrToneMapping.RENDER_MODE_SDR) {
                            colors.accent
                        } else {
                            colors.textPrimary
                        },
                        enabled = capabilities.hdr && isHdrRenderModeSupported,
                    )
                }
                if (onCaptureClick != null) {
                    PlayerCaptureTile(
                        onCloseMenu = onCloseMenu,
                        onCaptureClick = onCaptureClick,
                        style = RecordedPlayerMenuTileStyle,
                        modifier = Modifier.focusProperties { down = FocusRequester.Cancel },
                    )
                }
                VideoMenuTileItem(
                        title = stringResource(R.string.video_library_29905a96cd8a),
                        icon = Icons.Default.Tv,
                        subtitle = stringResource(if (isDataBroadcastingActive) R.string.video_showing else R.string.video_open),
                        onClick = onDataBroadcastingToggle,
                        modifier = Modifier
                            .then(if (initialFocusTile == "dataBroadcasting") Modifier.focusRequester(focusRequester) else Modifier)
                            .focusProperties { down = FocusRequester.Cancel },
                        contentColor = if (capabilities.dataBroadcasting && isDataBroadcastingActive) {
                            colors.accent
                        } else {
                            colors.textPrimary
                        },
                        enabled = dataBroadcastingEnabled,
                    )
                PlayerPiPTile(
                    onCloseMenu = onCloseMenu,
                    onPiPRequested = onPiPRequested,
                    style = RecordedPlayerMenuTileStyle,
                    modifier = Modifier.focusProperties { down = FocusRequester.Cancel },
                )
                PlayerScreenOffTile(
                    onCloseMenu = onCloseMenu,
                    onScreenOff = onScreenOff,
                    style = RecordedPlayerMenuTileStyle,
                    modifier = Modifier.focusProperties { down = FocusRequester.Cancel },
                )
                if (onSleepTimerClick != null) {
                    PlayerSleepTimerTile(
                        sleepTimerLabel = sleepTimerLabel,
                        onClick = onSleepTimerClick,
                        style = RecordedPlayerMenuTileStyle,
                        modifier = Modifier.focusProperties { down = FocusRequester.Cancel },
                    )
                }
                if (displaySettingsIntent != null) {
                    VideoMenuTileItem(
                        title = stringResource(R.string.video_library_2ded75781cf0),
                        icon = Icons.Default.Tune,
                        subtitle = stringResource(R.string.video_library_1e0eb4a269fa),
                        onClick = { runCatching { context.startActivity(displaySettingsIntent) } },
                        modifier = Modifier.focusProperties { down = FocusRequester.Cancel },
                        contentColor = colors.textPrimary,
                    )
                }
                if (soundSettingsIntent != null) {
                    VideoMenuTileItem(
                        title = stringResource(R.string.video_library_f0e857db4a22),
                        icon = Icons.Default.VolumeUp,
                        subtitle = stringResource(R.string.video_library_1e0eb4a269fa),
                        onClick = { runCatching { context.startActivity(soundSettingsIntent) } },
                        modifier = Modifier.focusProperties { down = FocusRequester.Cancel },
                        contentColor = colors.textPrimary,
                    )
                }
            }

            AnimatedVisibility(
                visible = selectedCategory == SubMenuCategory.QUICK_VIDEOS &&
                    (currentProgram != null || quickSwitchSections.isNotEmpty()),
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut()
            ) {
                if (quickSwitchSections.isNotEmpty()) {
                    QuickSwitchSectionsPanel(
                        sections = quickSwitchSections,
                        focusRequester = quickVideoListRequester,
                        upRequester = quickVideoButtonRequester,
                        onSelected = { item ->
                            item.onSelect()
                            selectedCategory = null
                            onCloseMenu()
                        },
                    )
                } else {
                    currentProgram?.let { program -> QuickVideoPanel(
                        currentProgram = program,
                        seriesPrograms = seriesPrograms,
                        quickPrograms = quickPrograms,
                        animeChannels = animeChannels,
                        backendType = backendType,
                        konomiIp = konomiIp,
                        konomiPort = konomiPort,
                        focusRequester = quickVideoListRequester,
                        upRequester = quickVideoButtonRequester,
                        onVideoSelect = {
                            onVideoSelect(it)
                            selectedCategory = null
                            onCloseMenu()
                        },
                        onChannelSelect = {
                            onChannelSelect(it)
                            selectedCategory = null
                            onCloseMenu()
                        }
                    ) }
                }
            }

            AnimatedVisibility(
                visible = selectedCategory == SubMenuCategory.QUALITY && capabilities.quality,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut()
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Spacer(Modifier.height(16.dp))
                    Box(
                        modifier = Modifier
                            .width(400.dp)
                            .height(2.dp)
                            .background(colors.textPrimary.copy(alpha = 0.2f))
                    )
                    Spacer(Modifier.height(16.dp))

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 32.dp, vertical = 8.dp)
                    ) {
                        availableQualities.forEachIndexed { index, quality ->
                            val isSelected = currentQuality.value == quality.value
                            val isInitialQualityFocus = isSelected ||
                                (index == 0 && availableQualities.none { it.value == currentQuality.value })

                            VideoMenuTileItem(
                                title = quality.label,
                                icon = if (isSelected) Icons.Default.CheckCircle else Icons.Default.Settings,
                                subtitle = if (isSelected) stringResource(R.string.video_selected) else "",
                                onClick = {
                                    onQualitySelect(quality)
                                    pendingReturnCategory = SubMenuCategory.QUALITY
                                    selectedCategory = null
                                },
                                width = 160.dp,
                                height = 100.dp,
                                modifier = Modifier
                                    .then(
                                        if (isInitialQualityFocus) Modifier.focusRequester(
                                            qualityListRequester
                                        ) else Modifier
                                    )
                                    .focusProperties {
                                        up = qualityButtonRequester
                                        down = FocusRequester.Cancel
                                    },
                                contentColor = colors.textPrimary
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun QuickSwitchSectionsPanel(
    sections: List<QuickSwitchSection>,
    focusRequester: FocusRequester,
    upRequester: FocusRequester,
    onSelected: (QuickSwitchEpisodeItem) -> Unit,
) {
    val colors = KomorebiTheme.colors
    val rowRequesters = remember(sections.size) {
        List(sections.size) { FocusRequester() }
    }
    val initialRowIndex = remember(sections) {
        sections.indexOfFirst { sec -> sec.items.any { it.isCurrent } }.takeIf { it >= 0 } ?: 0
    }

    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Spacer(Modifier.height(14.dp))
        Box(
            modifier = Modifier
                .width(480.dp)
                .height(2.dp)
                .background(colors.textPrimary.copy(alpha = 0.2f))
        )
        Spacer(Modifier.height(14.dp))

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 520.dp)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 32.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            sections.forEachIndexed { rowIndex, section ->
                val targetUp = if (rowIndex == 0) upRequester else rowRequesters[rowIndex - 1]
                val targetDown = rowRequesters.getOrNull(rowIndex + 1)
                val rowInitialFocusRequester = if (rowIndex == initialRowIndex) focusRequester else rowRequesters[rowIndex]
                val currentIdx = section.items.indexOfFirst { it.isCurrent }.takeIf { it >= 0 } ?: 0
                val listState = androidx.compose.foundation.lazy.rememberLazyListState(
                    initialFirstVisibleItemIndex = (currentIdx - 1).coerceAtLeast(0),
                )

                Column(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = section.title,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = colors.textPrimary,
                        modifier = Modifier.padding(start = 4.dp, bottom = 6.dp),
                    )
                    LazyRow(
                        state = listState,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        items(section.items, key = { it.id }) { item ->
                            val isFocusTarget = item.id == section.items[currentIdx].id
                            val reqModifier = if (isFocusTarget) {
                                Modifier
                                    .focusRequester(rowRequesters[rowIndex])
                                    .then(
                                        if (rowIndex == initialRowIndex) {
                                            Modifier.focusRequester(focusRequester)
                                        } else {
                                            Modifier
                                        },
                                    )
                            } else {
                                Modifier
                            }
                            QuickSwitchEpisodeCard(
                                item = item,
                                onClick = { onSelected(item) },
                                modifier = reqModifier
                                    .onPreviewKeyEvent { keyEvent ->
                                        if (keyEvent.type == KeyEventType.KeyDown && keyEvent.key == Key.DirectionUp) {
                                            runCatching { targetUp.requestFocus() }
                                            true
                                        } else {
                                            false
                                        }
                                    }
                                    .focusProperties {
                                        up = targetUp
                                        down = targetDown ?: FocusRequester.Cancel
                                    },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun QuickSwitchEpisodeCard(
    item: QuickSwitchEpisodeItem,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = KomorebiTheme.colors
    val context = LocalContext.current
    val imageModel = remember(item.thumbnailUrl, item.thumbnailHeaders) {
        if (item.thumbnailUrl.isNullOrBlank()) {
            null
        } else if (item.thumbnailHeaders.isEmpty()) {
            item.thumbnailUrl
        } else {
            ImageRequest.Builder(context)
                .data(item.thumbnailUrl)
                .apply {
                    item.thumbnailHeaders.forEach { (k, v) -> addHeader(k, v) }
                }
                .crossfade(false)
                .build()
        }
    }

    Surface(
        onClick = onClick,
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.06f),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = if (item.isCurrent) colors.accent.copy(alpha = 0.30f) else colors.surface.copy(alpha = 0.72f),
            focusedContainerColor = colors.textPrimary,
            contentColor = colors.textPrimary,
            focusedContentColor = if (colors.isDark) Color.Black else Color.White,
        ),
        shape = ClickableSurfaceDefaults.shape(shape = RoundedCornerShape(10.dp)),
        modifier = modifier.size(
            width = if (imageModel != null) 228.dp else 210.dp,
            height = if (imageModel != null) 88.dp else 64.dp,
        ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (imageModel != null) {
                AsyncImage(
                    model = imageModel,
                    placeholder = androidx.compose.ui.res.painterResource(com.beeregg2001.komorebi.R.drawable.dark_image),
                    error = androidx.compose.ui.res.painterResource(com.beeregg2001.komorebi.R.drawable.dark_image),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(width = 76.dp, height = 46.dp)
                        .background(Color.Black.copy(alpha = 0.2f), RoundedCornerShape(6.dp)),
                )
                Spacer(Modifier.width(10.dp))
            }
            Column(
                verticalArrangement = Arrangement.Center,
                modifier = Modifier.weight(1f),
            ) {
                Text(
                    text = item.title,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = if (item.isCurrent) FontWeight.Bold else FontWeight.Medium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (item.subtitle.isNotBlank()) {
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = item.subtitle,
                        style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        color = LocalContentColor.current.copy(alpha = 0.72f),
                    )
                }
            }
        }
    }
}

@Composable
private fun QuickVideoPanel(
    currentProgram: RecordedProgram,
    seriesPrograms: List<RecordedProgram>,
    quickPrograms: List<RecordedProgram>,
    animeChannels: List<Channel>,
    backendType: String,
    konomiIp: String,
    konomiPort: String,
    focusRequester: FocusRequester,
    upRequester: FocusRequester,
    onVideoSelect: (RecordedProgram) -> Unit,
    onChannelSelect: (Channel) -> Unit
) {
    val colors = KomorebiTheme.colors
    val recentFocusRequester = remember { FocusRequester() }
    val channelFocusRequester = remember { FocusRequester() }
    val seriesFocusRequester = if (seriesPrograms.isNotEmpty()) focusRequester else null
    val recentInitialFocusRequester =
        if (seriesPrograms.isEmpty() && quickPrograms.isNotEmpty()) focusRequester else recentFocusRequester
    val channelInitialFocusRequester =
        if (seriesPrograms.isEmpty() && quickPrograms.isEmpty()) focusRequester else channelFocusRequester

    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Spacer(Modifier.height(16.dp))
        Box(
            modifier = Modifier
                .width(480.dp)
                .height(2.dp)
                .background(colors.textPrimary.copy(alpha = 0.2f))
        )
        Spacer(Modifier.height(16.dp))

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 32.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            QuickVideoSection(
                title = stringResource(R.string.video_library_5281855f5a03),
                programs = seriesPrograms,
                currentProgramId = currentProgram.id,
                backendType = backendType,
                konomiIp = konomiIp,
                konomiPort = konomiPort,
                focusRequester = seriesFocusRequester,
                upRequester = upRequester,
                downRequester = if (quickPrograms.isNotEmpty()) recentFocusRequester else null,
                onVideoSelect = onVideoSelect
            )
            QuickVideoSection(
                title = stringResource(R.string.video_library_63fe5dfe0ff0),
                programs = quickPrograms,
                currentProgramId = currentProgram.id,
                backendType = backendType,
                konomiIp = konomiIp,
                konomiPort = konomiPort,
                focusRequester = recentInitialFocusRequester,
                upRequester = if (seriesPrograms.isNotEmpty()) focusRequester else upRequester,
                downRequester = if (animeChannels.isNotEmpty()) channelFocusRequester else null,
                onVideoSelect = onVideoSelect
            )
            QuickChannelSection(
                title = stringResource(R.string.video_library_3cd4bfdb8209),
                channels = animeChannels,
                focusRequester = channelInitialFocusRequester,
                upRequester = if (quickPrograms.isNotEmpty()) recentInitialFocusRequester else upRequester,
                onChannelSelect = onChannelSelect
            )
        }
    }
}

@Composable
private fun QuickVideoSection(
    title: String,
    programs: List<RecordedProgram>,
    currentProgramId: Int,
    backendType: String,
    konomiIp: String,
    konomiPort: String,
    focusRequester: FocusRequester?,
    upRequester: FocusRequester,
    downRequester: FocusRequester?,
    onVideoSelect: (RecordedProgram) -> Unit
) {
    val colors = KomorebiTheme.colors

    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Bold,
            color = colors.textPrimary,
            modifier = Modifier.padding(start = 4.dp, bottom = 8.dp)
        )

        if (programs.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(112.dp)
                    .background(colors.textPrimary.copy(alpha = 0.08f), RoundedCornerShape(12.dp)),
                contentAlignment = Alignment.Center
            ) {
                Text(stringResource(R.string.video_text_47d7ef1e56b2), color = colors.textSecondary)
            }
        } else {
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                contentPadding = PaddingValues(horizontal = 18.dp, vertical = 12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                items(programs, key = { it.id }) { program ->
                    val isSelected = program.id == currentProgramId
                    val requesterModifier =
                        if ((isSelected || program == programs.first()) && focusRequester != null) {
                            Modifier.focusRequester(focusRequester)
                        } else {
                            Modifier
                        }
                    QuickVideoCard(
                        program = program,
                        isSelected = isSelected,
                        backendType = backendType,
                        konomiIp = konomiIp,
                        konomiPort = konomiPort,
                        onClick = { onVideoSelect(program) },
                        modifier = requesterModifier
                            .onPreviewKeyEvent { keyEvent ->
                                if (keyEvent.type == KeyEventType.KeyDown && keyEvent.key == Key.DirectionUp) {
                                    runCatching { upRequester.requestFocus() }
                                    true
                                } else {
                                    false
                                }
                            }
                            .focusProperties {
                                up = upRequester
                                down = downRequester ?: FocusRequester.Cancel
                            }
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun QuickChannelSection(
    title: String,
    channels: List<Channel>,
    focusRequester: FocusRequester,
    upRequester: FocusRequester,
    onChannelSelect: (Channel) -> Unit
) {
    val colors = KomorebiTheme.colors

    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Bold,
            color = colors.textPrimary,
            modifier = Modifier.padding(start = 4.dp, bottom = 8.dp)
        )

        if (channels.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(84.dp)
                    .background(colors.textPrimary.copy(alpha = 0.08f), RoundedCornerShape(12.dp)),
                contentAlignment = Alignment.Center
            ) {
                Text(stringResource(R.string.video_text_d3c7bf8db474), color = colors.textSecondary)
            }
        } else {
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                contentPadding = PaddingValues(horizontal = 18.dp, vertical = 12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                items(channels, key = { it.id }) { channel ->
                    val requesterModifier =
                        if (channel == channels.first()) Modifier.focusRequester(focusRequester) else Modifier
                    QuickChannelCard(
                        channel = channel,
                        onClick = { onChannelSelect(channel) },
                        modifier = requesterModifier.focusProperties {
                            up = upRequester
                            down = FocusRequester.Cancel
                        }
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun QuickChannelCard(
    channel: Channel,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = KomorebiTheme.colors
    val focusedContentColor = if (colors.isDark) Color.Black else Color.White

    Surface(
        onClick = onClick,
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.08f),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = colors.surface.copy(alpha = 0.72f),
            focusedContainerColor = colors.textPrimary,
            contentColor = colors.textPrimary,
            focusedContentColor = focusedContentColor
        ),
        shape = ClickableSurfaceDefaults.shape(shape = RoundedCornerShape(12.dp)),
        modifier = modifier.size(width = 260.dp, height = 88.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .background(colors.accent.copy(alpha = 0.18f), RoundedCornerShape(10.dp)),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Default.Tv, contentDescription = null, tint = colors.accent)
            }
            Spacer(Modifier.width(12.dp))
            Column(verticalArrangement = Arrangement.Center, modifier = Modifier.weight(1f)) {
                Text(
                    text = channel.programPresent?.let {
                        decorateLiveProgramTitle(it.title, it, channel.hasPaidProgram)
                    } ?: channel.name,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(4.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = channel.name,
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (channel.hasPaidProgram) {
                        PaidProgramBadge(compact = true)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun QuickVideoCard(
    program: RecordedProgram,
    isSelected: Boolean,
    backendType: String,
    konomiIp: String,
    konomiPort: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = KomorebiTheme.colors
    val thumbnailUrl = program.directThumbnailUrl ?: program.apiThumbnailUrl
    ?: UrlBuilder.getThumbnailUrl(backendType, konomiIp, konomiPort, program.id.toString())

    Surface(
        onClick = onClick,
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.08f),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = if (isSelected) colors.surface else colors.surface.copy(alpha = 0.7f),
            focusedContainerColor = colors.textPrimary,
            contentColor = colors.textPrimary,
            focusedContentColor = if (colors.isDark) Color.Black else Color.White
        ),
        shape = ClickableSurfaceDefaults.shape(shape = RoundedCornerShape(12.dp)),
        modifier = modifier
            .size(width = 240.dp, height = 112.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            AsyncImage(
                model = program.recordedThumbnailModel(thumbnailUrl),
                placeholder = androidx.compose.ui.res.painterResource(com.beeregg2001.komorebi.R.drawable.dark_image),
                error = androidx.compose.ui.res.painterResource(com.beeregg2001.komorebi.R.drawable.dark_image),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(width = 86.dp, height = 52.dp)
                    .background(Color.Black.copy(alpha = 0.2f), RoundedCornerShape(6.dp))
            )
            Spacer(Modifier.width(12.dp))
            Column(verticalArrangement = Arrangement.Center, modifier = Modifier.weight(1f)) {
                Text(
                    text = maskSpoilerTitle(androidx.compose.ui.platform.LocalContext.current, 
                        program.title,
                        enabled = LocalSpoilerBlurEnabled.current,
                        isWatched = program.playbackPosition > 5.0,
                    ),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = program.seriesName?.takeIf { it.isNotBlank() }
                        ?: program.channel?.name
                        ?: "",
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = LocalContentColor.current.copy(alpha = 0.7f)
                )
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun VideoMenuTileItem(
    title: String,
    icon: ImageVector,
    subtitle: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    width: Dp = 160.dp,
    height: Dp = 100.dp,
    contentColor: Color = Color.White
) {
    PlayerMenuTile(
        title = title,
        icon = icon,
        subtitle = subtitle,
        onClick = onClick,
        style = RecordedPlayerMenuTileStyle,
        modifier = modifier,
        enabled = enabled,
        width = width,
        height = height,
        contentColor = contentColor
    )
}
