@file:OptIn(ExperimentalComposeUiApi::class, ExperimentalTvMaterial3Api::class)

package com.beeregg2001.komorebi.ui.live

import android.content.Intent
import android.provider.Settings
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.focus.*
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.*
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.*
import com.beeregg2001.komorebi.R
import androidx.activity.compose.BackHandler
import com.beeregg2001.komorebi.common.safeRequestFocusWithRetry
import com.beeregg2001.komorebi.data.model.AudioMode
import com.beeregg2001.komorebi.data.model.Channel
import kotlinx.coroutines.delay
import com.beeregg2001.komorebi.data.model.StreamQuality
import com.beeregg2001.komorebi.data.model.StreamSource
import com.beeregg2001.komorebi.media.subtitle.NativeCaptionLanguage
import com.beeregg2001.komorebi.ui.theme.KomorebiTheme
import com.beeregg2001.komorebi.ui.player.LivePlayerMenuTileStyle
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
import com.beeregg2001.komorebi.ui.player.PlayerSubMenuContainer

enum class LiveSubMenuCategory {
    QUICK_CHANNELS, AUDIO, QUALITY, SOURCE
}

private const val TAG = "LivePlayerSubMenu"

@Composable
fun LiveTopSubMenuUI(
    mainBackendType: String,
    currentStreamSource: StreamSource,
    isEdcbDirect: Boolean,
    availableSources: List<StreamSource>,
    currentAudioMode: AudioMode,
    isSubtitleEnabled: Boolean,
    subtitleLanguages: List<NativeCaptionLanguage>,
    currentSubtitleLanguageId: Int,
    currentQuality: StreamQuality,
    isCommentEnabled: Boolean,
    isLCropEnabled: Boolean,
    isRecording: Boolean,
    canStartChasePlayback: Boolean,
    isChasePlaybackResolving: Boolean,
    chasePlaybackMessage: String? = null,
    isRecordActionSubmitting: Boolean,
    recordActionMessage: String? = null,
    isSignalInfoVisible: Boolean,
    hdrRenderMode: String,
    isHdrToSdrToneMappingSupported: Boolean,
    isDualDisplayMode: Boolean,
    isDataBroadcastingAvailable: Boolean,
    groupedChannels: Map<String, List<Channel>>,
    currentChannelId: String,
    onMiniPlayerSelectionRequested: () -> Unit,
    onDualDisplayToggle: () -> Unit,
    onSwapScreens: () -> Unit,
    onChannelSelect: (Channel) -> Unit,
    onChasePlayback: () -> Unit,
    onRecordToggle: () -> Unit,
    onSignalInfoToggle: () -> Unit,
    onHdrRenderModeToggle: () -> Unit,
    onDataBroadcastingToggle: () -> Unit,
    focusRequester: FocusRequester,
    logoUrls: Map<String, String>,
    shouldCropLogo: Boolean,
    onSourceSelect: (StreamSource, Boolean) -> Unit,
    onAudioToggle: () -> Unit,
    onSubtitleToggle: () -> Unit,
    onSubtitleLanguageToggle: () -> Unit,
    onQualitySelect: (StreamQuality) -> Unit,
    onCommentToggle: () -> Unit,
    onLCropToggle: () -> Unit,
    onCloseMenu: () -> Unit,
    onPiPRequested: () -> Unit = {},
    onScreenOff: () -> Unit = {},
    availableQualities: List<StreamQuality> = StreamQuality.DEFAULT_QUALITIES,
    onTifSourceSelect: (() -> Unit)? = null,
    isTifSource: Boolean = false,
    onCaptureClick: (() -> Unit)? = null,
    sleepTimerLabel: String? = null,
    onSleepTimerClick: (() -> Unit)? = null,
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
    var selectedCategory by remember { mutableStateOf<LiveSubMenuCategory?>(null) }
    val listFocusRequester = remember { FocusRequester() }
    val quickChannelButtonRequester = remember { FocusRequester() }
    val audioButtonRequester = remember { FocusRequester() }
    val showHdrTile = isHdrToSdrToneMappingSupported
    var hdrTileFocused by remember { mutableStateOf(false) }
    val restoreFocusAfterHdrRemoval = !showHdrTile && hdrTileFocused
    LaunchedEffect(showHdrTile) {
        if (restoreFocusAfterHdrRemoval) {
            withFrameNanos { }
            audioButtonRequester.safeRequestFocusWithRetry(TAG)
            hdrTileFocused = false
        }
    }
    val mainQualityButtonRequester = remember { FocusRequester() }
    val mainSourceButtonRequester = remember { FocusRequester() }

    // ★ 修正: name を value に変更して Unresolved reference エラーを解消
    val effectiveQualities = remember(isDualDisplayMode, availableQualities) {
        if (isDualDisplayMode) {
            availableQualities.filter { !it.value.contains("1080") && !it.label.contains("1080") }
        } else {
            availableQualities
        }
    }

    // ★ 修正: name を value に変更して Unresolved reference エラーを解消
    val effectiveQuality = remember(currentQuality, isDualDisplayMode, effectiveQualities) {
        if (isDualDisplayMode && (currentQuality.value.contains("1080") || currentQuality.label.contains(
                "1080"
            ))
        ) {
            effectiveQualities.find { it.value.contains("720") || it.label.contains("720") }
                ?: effectiveQualities.firstOrNull()
                ?: currentQuality
        } else {
            currentQuality
        }
    }

    var pendingReturnCategory by remember { mutableStateOf<LiveSubMenuCategory?>(null) }
    var interactionTick by remember { mutableIntStateOf(0) }
    val currentOnCloseMenu by rememberUpdatedState(onCloseMenu)

    LaunchedEffect(interactionTick, selectedCategory) {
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

    BackHandler {
        handleBack()
    }

    LaunchedEffect(isDualDisplayMode) {
        withFrameNanos { }
        val target = if (isDualDisplayMode) quickChannelButtonRequester else audioButtonRequester
        target.safeRequestFocusWithRetry(TAG)
    }

    LaunchedEffect(selectedCategory) {
        withFrameNanos { }
        if (selectedCategory != null) {
            listFocusRequester.safeRequestFocusWithRetry(
                tag = TAG,
                maxRetries = 8,
                delayMillis = 80L,
                isCurrent = { selectedCategory != null }
            )
        } else {
            val returnTarget = when (pendingReturnCategory) {
                LiveSubMenuCategory.QUICK_CHANNELS -> quickChannelButtonRequester
                LiveSubMenuCategory.QUALITY -> mainQualityButtonRequester
                LiveSubMenuCategory.SOURCE -> mainSourceButtonRequester
                else -> null
            }
            pendingReturnCategory = null
            returnTarget?.safeRequestFocusWithRetry(
                tag = TAG,
                maxRetries = 8,
                delayMillis = 80L,
                isCurrent = { selectedCategory == null }
            )
        }
    }

    PlayerSubMenuContainer(
        modifier = Modifier
            .onPreviewKeyEvent { keyEvent ->
                if (keyEvent.type == KeyEventType.KeyDown) {
                    interactionTick++
                }
                if (keyEvent.nativeKeyEvent.keyCode == android.view.KeyEvent.KEYCODE_BACK ||
                    keyEvent.nativeKeyEvent.keyCode == android.view.KeyEvent.KEYCODE_ESCAPE
                ) {
                    if (keyEvent.type != KeyEventType.KeyDown) return@onPreviewKeyEvent true
                    handleBack()
                    true
                } else false
            }
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.fillMaxWidth()
        ) {
            val sourceSubtitle = when {
                isTifSource -> "TIF"
                currentStreamSource == StreamSource.EDCB && isEdcbDirect -> "EDCB (TCP)"
                currentStreamSource == StreamSource.EDCB && !isEdcbDirect -> stringResource(R.string.live_menu_edcb_transcode)
                currentStreamSource == StreamSource.EPGSTATION -> "EPGStation"
                currentStreamSource == StreamSource.MIRAKURUN -> "Mirakurun"
                else -> "KonomiTV"
            }

            val activeSourceLabel = when {
                isTifSource -> "TIF"
                currentStreamSource == StreamSource.EDCB && isEdcbDirect -> stringResource(R.string.live_menu_edcb_direct)
                currentStreamSource == StreamSource.EDCB && !isEdcbDirect -> stringResource(R.string.live_menu_edcb_transcode)
                currentStreamSource == StreamSource.EPGSTATION -> "EPGStation"
                currentStreamSource == StreamSource.MIRAKURUN -> "Mirakurun"
                else -> "KonomiTV"
            }
            val currentSubtitleLanguage = subtitleLanguages.firstOrNull {
                it.id == currentSubtitleLanguageId
            } ?: subtitleLanguages.firstOrNull()

            val grQuickChannels = remember(groupedChannels) {
                groupedChannels["GR"].orEmpty()
                    .filter { it.isDisplay && it.isWatchable && !it.is_subchannel }
                    .sortedWith(compareBy<Channel> { it.remocon_Id?.takeIf { id -> id > 0 } ?: Int.MAX_VALUE }
                        .thenBy { it.channelNumber })
                    .take(10)
            }
            val animeChannels = remember(groupedChannels) {
                groupedChannels.values.flatten()
                    .filter { it.isDisplay && it.isWatchable && !it.is_subchannel && it.isAnimeNow() }
                    .distinctBy { it.id }
                    .sortedWith(compareBy<Channel> { if (it.type == "GR") 0 else 1 }
                        .thenBy { it.remocon_Id?.takeIf { id -> id > 0 } ?: Int.MAX_VALUE }
                        .thenBy { it.channelNumber })
                    .take(12)
            }

            val qualitySubtitle = if (isTifSource) stringResource(R.string.live_menu_tif_native) else effectiveQuality.label

            // --- メインタイルメニュー行 ---
            Row(
                horizontalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterHorizontally),
                modifier = Modifier
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 32.dp, vertical = 8.dp)
            ) {
                LiveMenuTileItem(
                    title = stringResource(R.string.live_menu_quick_channel), icon = Icons.Default.Tv,
                    subtitle = stringResource(R.string.live_menu_favorites_anime),
                    onClick = {
                        selectedCategory =
                            if (selectedCategory == LiveSubMenuCategory.QUICK_CHANNELS) null else LiveSubMenuCategory.QUICK_CHANNELS
                    },
                    modifier = Modifier
                        .focusRequester(quickChannelButtonRequester)
                        .then(if (isDualDisplayMode) Modifier.focusRequester(focusRequester) else Modifier)
                        .focusProperties {
                            if (selectedCategory != LiveSubMenuCategory.QUICK_CHANNELS) down =
                                FocusRequester.Cancel
                        },
                    contentColor = colors.textPrimary
                )

                if (isDualDisplayMode) {
                    LiveMenuTileItem(
                        title = stringResource(R.string.live_menu_dual_screen), icon = Icons.Default.PictureInPicture,
                        subtitle = stringResource(R.string.live_menu_end),
                        onClick = { onDualDisplayToggle(); onCloseMenu() },
                        modifier = Modifier.focusProperties { down = FocusRequester.Cancel },
                        contentColor = colors.textPrimary
                    )

                    LiveMenuTileItem(
                        title = stringResource(R.string.live_menu_swap_sides), icon = Icons.Default.SwapHoriz,
                        subtitle = stringResource(R.string.live_menu_swap_screens),
                        onClick = { onSwapScreens(); onCloseMenu() },
                        modifier = Modifier.focusProperties { down = FocusRequester.Cancel },
                        contentColor = colors.textPrimary
                    )

                    LiveMenuTileItem(
                        title = stringResource(R.string.live_menu_subtitles), icon = Icons.Default.ClosedCaption,
                        subtitle = if (isSubtitleEnabled) stringResource(R.string.live_menu_show) else stringResource(R.string.live_menu_hide),
                        onClick = onSubtitleToggle,
                        modifier = Modifier.focusProperties { down = FocusRequester.Cancel },
                        contentColor = colors.textPrimary
                    )

                    if (subtitleLanguages.size > 1 && currentSubtitleLanguage != null) {
                        LiveMenuTileItem(
                            title = stringResource(R.string.live_menu_subtitle_language), icon = Icons.Default.Translate,
                            subtitle = stringResource(R.string.live_menu_subtitle_language_value, currentSubtitleLanguage.id, currentSubtitleLanguage.displayName),
                            onClick = onSubtitleLanguageToggle,
                            modifier = Modifier
                                .focusProperties { down = FocusRequester.Cancel }
                                .semantics { if (isChasePlaybackResolving) disabled() },
                            contentColor = colors.textPrimary
                        )
                    }

                    LiveMenuTileItem(
                        title = stringResource(R.string.live_menu_quality), icon = Icons.Default.Settings,
                        subtitle = qualitySubtitle,
                        onClick = {
                            selectedCategory =
                                if (selectedCategory == LiveSubMenuCategory.QUALITY) null else LiveSubMenuCategory.QUALITY
                        },
                        modifier = Modifier
                            .focusRequester(mainQualityButtonRequester)
                            .focusProperties {
                                if (selectedCategory != LiveSubMenuCategory.QUALITY) down =
                                    FocusRequester.Cancel
                            },
                        contentColor = colors.textPrimary
                    )
                } else {
                    if (isRecording) {
                        LiveMenuTileItem(
                            title = stringResource(R.string.live_menu_chase_playback),
                            icon = Icons.Default.PlayCircle,
                            subtitle = if (isChasePlaybackResolving) stringResource(R.string.live_menu_checking_recording)
                                else if (canStartChasePlayback) stringResource(R.string.live_menu_play_recording) else stringResource(R.string.live_menu_check_recording),
                            onClick = { if (!isChasePlaybackResolving) onChasePlayback() },
                            modifier = Modifier.focusProperties { down = FocusRequester.Cancel }
                                .semantics { if (isChasePlaybackResolving) disabled() },
                            // Keep the focused tile usable while the click guard prevents a duplicate request.
                            enabled = true,
                            contentColor = if (isChasePlaybackResolving) colors.textPrimary.copy(alpha = 0.55f) else colors.accent
                        )
                    }

                    LiveMenuTileItem(
                        title = if (isRecording) stringResource(R.string.live_menu_stop_recording) else stringResource(R.string.live_menu_start_recording),
                        icon = if (isRecording) Icons.Default.StopCircle else Icons.Default.RadioButtonChecked,
                        subtitle = if (isRecordActionSubmitting) stringResource(R.string.live_menu_processing) else if (isRecording) stringResource(R.string.live_menu_recording) else stringResource(R.string.live_menu_record_program),
                        onClick = { if (!isRecordActionSubmitting) onRecordToggle() },
                        modifier = Modifier
                            .focusProperties { down = FocusRequester.Cancel }
                            .semantics { if (isRecordActionSubmitting) disabled() },
                        enabled = true,
                        contentColor = if (isRecordActionSubmitting) colors.textPrimary.copy(alpha = 0.55f)
                        else if (isRecording) Color(0xFFFF5252) else colors.textPrimary
                    )

                    LiveMenuTileItem(
                        title = stringResource(R.string.live_menu_dual_screen), icon = Icons.Default.PictureInPicture,
                        subtitle = stringResource(R.string.live_menu_start),
                        onClick = { onDualDisplayToggle(); onCloseMenu() },
                        modifier = Modifier.focusProperties { down = FocusRequester.Cancel },
                        contentColor = colors.textPrimary
                    )

                    LiveMenuTileItem(
                        title = stringResource(R.string.live_menu_mini_player),
                        icon = Icons.Default.PictureInPictureAlt,
                        subtitle = stringResource(R.string.live_menu_select_channel_recording),
                        onClick = onMiniPlayerSelectionRequested,
                        modifier = Modifier.focusProperties { down = FocusRequester.Cancel },
                        contentColor = colors.textPrimary
                    )

                    PlayerAudioTile(
                        subtitle = if (currentAudioMode == AudioMode.MAIN) stringResource(R.string.live_menu_main_audio) else stringResource(R.string.live_menu_secondary_audio),
                        onClick = onAudioToggle,
                        style = LivePlayerMenuTileStyle,
                        modifier = Modifier
                            .focusRequester(audioButtonRequester)
                            .focusRequester(focusRequester)
                            .focusProperties { down = FocusRequester.Cancel },
                    )

                    LiveMenuTileItem(
                        title = stringResource(R.string.live_menu_signal_info), icon = Icons.Default.Info,
                        subtitle = if (isSignalInfoVisible) stringResource(R.string.live_menu_visible) else stringResource(R.string.live_menu_hide),
                        onClick = { onSignalInfoToggle(); onCloseMenu() },
                        modifier = Modifier.focusProperties { down = FocusRequester.Cancel },
                        contentColor = colors.textPrimary
                    )

                    if (showHdrTile) {
                        LiveMenuTileItem(
                            title = stringResource(R.string.live_menu_hdr_display),
                            icon = Icons.Default.HighQuality,
                            subtitle = if (hdrRenderMode == "SDR_TONE_MAP") stringResource(R.string.live_menu_sdr_conversion) else stringResource(R.string.live_menu_hlg_original),
                            onClick = onHdrRenderModeToggle,
                            modifier = Modifier.onFocusChanged { if (showHdrTile) hdrTileFocused = it.isFocused }
                                .focusProperties { down = FocusRequester.Cancel },
                            contentColor = if (hdrRenderMode == "SDR_TONE_MAP") colors.accent else colors.textPrimary
                        )
                    }

                    LiveMenuTileItem(
                        title = stringResource(R.string.live_menu_data_broadcast),
                        icon = ImageVector.vectorResource(R.drawable.ic_data_broadcasting),
                        subtitle = if (isDataBroadcastingAvailable) stringResource(R.string.live_menu_open) else stringResource(R.string.live_menu_only_4k),
                        onClick = onDataBroadcastingToggle,
                        modifier = Modifier.focusProperties { down = FocusRequester.Cancel },
                        enabled = isDataBroadcastingAvailable,
                        contentColor = colors.textPrimary
                    )

                    PlayerSubtitleTile(
                        subtitle = if (isSubtitleEnabled) stringResource(R.string.live_menu_show) else stringResource(R.string.live_menu_hide),
                        onClick = onSubtitleToggle,
                        style = LivePlayerMenuTileStyle,
                        modifier = Modifier.focusProperties { down = FocusRequester.Cancel },
                    )

                    if (subtitleLanguages.size > 1 && currentSubtitleLanguage != null) {
                        PlayerSubtitleLanguageTile(
                            subtitle = stringResource(R.string.live_menu_subtitle_language_value, currentSubtitleLanguage.id, currentSubtitleLanguage.displayName),
                            onClick = onSubtitleLanguageToggle,
                            style = LivePlayerMenuTileStyle,
                            modifier = Modifier.focusProperties { down = FocusRequester.Cancel },
                        )
                    }

                    PlayerLCropTile(
                        enabledState = isLCropEnabled,
                        onClick = onLCropToggle,
                        style = LivePlayerMenuTileStyle,
                        modifier = Modifier.focusProperties { down = FocusRequester.Cancel },
                    )

                    PlayerCommentTile(
                        isCommentEnabled = isCommentEnabled,
                        onClick = onCommentToggle,
                        style = LivePlayerMenuTileStyle,
                        modifier = Modifier.focusProperties { down = FocusRequester.Cancel },
                    )

                    LiveMenuTileItem(
                        title = stringResource(R.string.live_menu_quality), icon = Icons.Default.HighQuality,
                        subtitle = qualitySubtitle,
                        onClick = {
                            selectedCategory =
                                if (selectedCategory == LiveSubMenuCategory.QUALITY) null else LiveSubMenuCategory.QUALITY
                        },
                        modifier = Modifier
                            .focusRequester(mainQualityButtonRequester)
                            .focusProperties {
                                if (selectedCategory != LiveSubMenuCategory.QUALITY) down =
                                    FocusRequester.Cancel
                            },
                        contentColor = colors.textPrimary
                    )

                    LiveMenuTileItem(
                        title = stringResource(R.string.live_menu_source), icon = Icons.Default.CastConnected,
                        subtitle = sourceSubtitle,
                        onClick = {
                            selectedCategory =
                                if (selectedCategory == LiveSubMenuCategory.SOURCE) null else LiveSubMenuCategory.SOURCE
                        },
                        modifier = Modifier
                            .focusRequester(mainSourceButtonRequester)
                            .focusProperties {
                                if (selectedCategory != LiveSubMenuCategory.SOURCE) down =
                                    FocusRequester.Cancel
                            },
                        contentColor = colors.textPrimary
                    )
                }

                if (onCaptureClick != null) {
                    PlayerCaptureTile(
                        onCloseMenu = onCloseMenu,
                        onCaptureClick = onCaptureClick,
                        style = LivePlayerMenuTileStyle,
                        modifier = Modifier.focusProperties { down = FocusRequester.Cancel },
                    )
                }
                PlayerPiPTile(
                    onCloseMenu = onCloseMenu,
                    onPiPRequested = onPiPRequested,
                    style = LivePlayerMenuTileStyle,
                    modifier = Modifier.focusProperties { down = FocusRequester.Cancel },
                )
                PlayerScreenOffTile(
                    onCloseMenu = onCloseMenu,
                    onScreenOff = onScreenOff,
                    style = LivePlayerMenuTileStyle,
                    modifier = Modifier.focusProperties { down = FocusRequester.Cancel },
                )
                if (onSleepTimerClick != null) {
                    PlayerSleepTimerTile(
                        sleepTimerLabel = sleepTimerLabel,
                        onClick = onSleepTimerClick,
                        style = LivePlayerMenuTileStyle,
                        modifier = Modifier.focusProperties { down = FocusRequester.Cancel },
                    )
                }
                if (displaySettingsIntent != null) {
                    LiveMenuTileItem(
                        title = stringResource(R.string.live_menu_quality_settings),
                        icon = Icons.Default.Tune,
                        subtitle = stringResource(R.string.live_menu_device_settings),
                        onClick = { runCatching { context.startActivity(displaySettingsIntent) } },
                        modifier = Modifier.focusProperties { down = FocusRequester.Cancel },
                        contentColor = colors.textPrimary
                    )
                }
                if (soundSettingsIntent != null) {
                    LiveMenuTileItem(
                        title = stringResource(R.string.live_menu_audio_settings),
                        icon = Icons.Default.VolumeUp,
                        subtitle = stringResource(R.string.live_menu_device_settings),
                        onClick = { runCatching { context.startActivity(soundSettingsIntent) } },
                        modifier = Modifier.focusProperties { down = FocusRequester.Cancel },
                        contentColor = colors.textPrimary
                    )
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .padding(horizontal = 32.dp),
                contentAlignment = Alignment.Center,
            ) {
                val feedback = chasePlaybackMessage ?: recordActionMessage
                Text(
                    text = feedback ?: " ",
                    style = MaterialTheme.typography.bodySmall,
                    color = if (feedback == null) Color.Transparent else colors.textPrimary,
                    maxLines = 2,
                )
            }

            // --- 展開メニュー: クイック選局 ---
            AnimatedVisibility(
                visible = selectedCategory == LiveSubMenuCategory.QUICK_CHANNELS,
                enter = EnterTransition.None,
                exit = ExitTransition.None
            ) {
                QuickChannelPanel(
                    grChannels = grQuickChannels,
                    animeChannels = animeChannels,
                    currentChannelId = currentChannelId,
                    onChannelSelect = {
                        onChannelSelect(it)
                        selectedCategory = null
                        onCloseMenu()
                    },
                    logoUrls = logoUrls,
                    shouldCropLogo = shouldCropLogo,
                    focusRequester = listFocusRequester,
                    upRequester = quickChannelButtonRequester
                )
            }

            // --- 展開メニュー: 画質 ---
            AnimatedVisibility(
                visible = selectedCategory == LiveSubMenuCategory.QUALITY,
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
                        if (onTifSourceSelect != null) {
                            LiveMenuTileItem(
                                title = stringResource(R.string.live_menu_tif_native),
                                icon = if (isTifSource) Icons.Default.CheckCircle else Icons.Default.Tv,
                                subtitle = if (isTifSource) stringResource(R.string.live_menu_selected) else stringResource(R.string.live_menu_direct_output),
                                onClick = {
                                    onTifSourceSelect()
                                    pendingReturnCategory = LiveSubMenuCategory.QUALITY
                                    selectedCategory = null
                                },
                                width = 160.dp,
                                height = 100.dp,
                                modifier = Modifier
                                    .then(if (isTifSource) Modifier.focusRequester(listFocusRequester) else Modifier)
                                    .focusProperties {
                                        up = mainQualityButtonRequester
                                        down = FocusRequester.Cancel
                                    },
                                contentColor = colors.textPrimary
                            )
                        }

                        effectiveQualities.forEachIndexed { index, quality ->
                            val isSelected = !isTifSource && effectiveQuality.value == quality.value
                            val shouldAttachListFocus = isSelected ||
                                (!isTifSource && index == 0 && effectiveQualities.none { it.value == effectiveQuality.value }) ||
                                (isTifSource && onTifSourceSelect == null && index == 0)

                            LiveMenuTileItem(
                                title = quality.label,
                                icon = if (isSelected) Icons.Default.CheckCircle else Icons.Default.Settings,
                                subtitle = if (isSelected) stringResource(R.string.live_menu_selected) else "",
                                onClick = {
                                    onQualitySelect(quality)
                                    pendingReturnCategory = LiveSubMenuCategory.QUALITY
                                    selectedCategory = null
                                },
                                width = 160.dp,
                                height = 100.dp,
                                modifier = Modifier
                                    .then(
                                        if (shouldAttachListFocus) Modifier.focusRequester(
                                            listFocusRequester
                                        ) else Modifier
                                    )
                                    .focusProperties {
                                        up = mainQualityButtonRequester
                                        down = FocusRequester.Cancel
                                    },
                                contentColor = colors.textPrimary
                            )
                        }
                    }
                }
            }

            // --- 展開メニュー: ソース ---
            AnimatedVisibility(
                visible = selectedCategory == LiveSubMenuCategory.SOURCE,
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
                        val sourceOptions = mutableListOf<Pair<String, () -> Unit>>()
                        onTifSourceSelect?.let { sourceOptions.add("TIF" to it) }
                        if (availableSources.contains(StreamSource.KONOMITV)) {
                            sourceOptions.add("KonomiTV" to {
                                onSourceSelect(StreamSource.KONOMITV, false)
                            })
                        }
                        if (availableSources.contains(StreamSource.EDCB)) {
                            if (mainBackendType == "EDCB") {
                                sourceOptions.add(stringResource(R.string.live_menu_edcb_transcode) to {
                                    onSourceSelect(StreamSource.EDCB, false)
                                })
                            }
                            sourceOptions.add(stringResource(R.string.live_menu_edcb_direct) to {
                                onSourceSelect(StreamSource.EDCB, true)
                            })
                        }
                        if (availableSources.contains(StreamSource.EPGSTATION)) {
                            sourceOptions.add("EPGStation" to {
                                onSourceSelect(StreamSource.EPGSTATION, false)
                            })
                        }
                        if (availableSources.contains(StreamSource.MIRAKURUN)) {
                            sourceOptions.add("Mirakurun" to {
                                onSourceSelect(StreamSource.MIRAKURUN, false)
                            })
                        }

                        sourceOptions.forEachIndexed { index, (label, action) ->
                            val isSelected = label == activeSourceLabel

                            LiveMenuTileItem(
                                title = label,
                                icon = if (isSelected) Icons.Default.CheckCircle else Icons.Default.Dns,
                                subtitle = if (isSelected) stringResource(R.string.live_menu_selected) else "",
                                onClick = {
                                    action()
                                    pendingReturnCategory = LiveSubMenuCategory.SOURCE
                                    selectedCategory = null
                                },
                                width = 160.dp,
                                height = 100.dp,
                                modifier = Modifier
                                    .then(
                                        if (isSelected || (index == 0 && sourceOptions.none { it.first == activeSourceLabel })) Modifier.focusRequester(
                                            listFocusRequester
                                        ) else Modifier
                                    )
                                    .focusProperties {
                                        up = mainSourceButtonRequester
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

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun LiveMenuTileItem(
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
        style = LivePlayerMenuTileStyle,
        modifier = modifier,
        enabled = enabled,
        width = width,
        height = height,
        contentColor = contentColor
    )
}

@Composable
private fun QuickChannelPanel(
    grChannels: List<Channel>,
    animeChannels: List<Channel>,
    currentChannelId: String,
    onChannelSelect: (Channel) -> Unit,
    logoUrls: Map<String, String>,
    shouldCropLogo: Boolean,
    focusRequester: FocusRequester,
    upRequester: FocusRequester
) {
    val colors = KomorebiTheme.colors
    val animeFocusRequester = remember { FocusRequester() }
    val animeInitialFocusRequester = if (grChannels.isEmpty()) focusRequester else animeFocusRequester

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
            QuickChannelSection(
                title = "GR",
                channels = grChannels,
                currentChannelId = currentChannelId,
                onChannelSelect = onChannelSelect,
                logoUrls = logoUrls,
                shouldCropLogo = shouldCropLogo,
                focusRequester = focusRequester,
                upRequester = upRequester,
                downRequester = if (animeChannels.isNotEmpty()) animeInitialFocusRequester else null,
                modifier = Modifier.fillMaxWidth()
            )
            QuickChannelSection(
                title = stringResource(R.string.live_menu_onair_anime),
                channels = animeChannels,
                currentChannelId = currentChannelId,
                onChannelSelect = onChannelSelect,
                logoUrls = logoUrls,
                shouldCropLogo = shouldCropLogo,
                focusRequester = animeInitialFocusRequester,
                upRequester = if (grChannels.isNotEmpty()) focusRequester else upRequester,
                downRequester = null,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Composable
private fun QuickChannelSection(
    title: String,
    channels: List<Channel>,
    currentChannelId: String,
    onChannelSelect: (Channel) -> Unit,
    logoUrls: Map<String, String>,
    shouldCropLogo: Boolean,
    focusRequester: FocusRequester?,
    upRequester: FocusRequester,
    downRequester: FocusRequester?,
    modifier: Modifier = Modifier
) {
    val colors = KomorebiTheme.colors

    Column(modifier = modifier) {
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
                    .height(90.dp)
                    .background(
                        colors.textPrimary.copy(alpha = 0.08f),
                        RoundedCornerShape(12.dp)
                    ),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = stringResource(R.string.live_menu_no_matching_channel),
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.textSecondary
                )
            }
        } else {
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                contentPadding = PaddingValues(horizontal = 4.dp, vertical = 8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                items(channels, key = { it.id }) { channel ->
                    val isSelected = channel.id == currentChannelId
                    val requesterModifier =
                        if ((isSelected || channel == channels.first()) && focusRequester != null) {
                            Modifier.focusRequester(focusRequester)
                        } else {
                            Modifier
                        }

                    ChannelCardItem(
                        channel = channel,
                        isSelected = isSelected,
                        logoUrl = logoUrls.logoUrlFor(channel),
                        shouldCropLogo = shouldCropLogo,
                        onClick = { onChannelSelect(channel) },
                        modifier = requesterModifier.focusProperties {
                            up = upRequester
                            down = downRequester ?: FocusRequester.Cancel
                        }
                    )
                }
            }
        }
    }
}

private fun Channel.isAnimeNow(): Boolean {
    val program = programPresent ?: return false
    val genreHit = program.genres?.any {
        it.major.contains("アニメ") || it.middle.contains("アニメ")
    } == true
    if (genreHit) return true

    val text = buildString {
        append(program.title)
        append(' ')
        append(program.description)
        program.detail?.values?.forEach {
            append(' ')
            append(it)
        }
    }
    return text.contains("アニメ") || text.contains("anime", ignoreCase = true)
}
