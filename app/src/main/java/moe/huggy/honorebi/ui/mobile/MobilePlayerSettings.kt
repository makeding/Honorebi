package moe.huggy.honorebi.ui.mobile

import android.text.format.DateUtils
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.beeregg2001.komorebi.R
import com.beeregg2001.komorebi.data.model.AudioMode
import com.beeregg2001.komorebi.data.model.ChapterInfo
import com.beeregg2001.komorebi.data.model.CmSkipMode
import com.beeregg2001.komorebi.data.model.StreamQuality
import com.beeregg2001.komorebi.ui.player.PlayerCropState
import com.beeregg2001.komorebi.ui.player.PlayerZoomOrigin
import com.beeregg2001.komorebi.ui.video.player.PLAYBACK_SPEEDS
import com.beeregg2001.komorebi.ui.video.player.displayLabel
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

internal data class MobileSettingsOption(
    val id: String,
    val label: String,
    val subtitle: String? = null,
    val selected: Boolean = false,
    val onSelect: () -> Unit,
)

internal enum class MobileSettingsSubPage {
    MAIN,
    QUALITY,
    SOURCE,
    SPEED,
    AUDIO,
    SUBTITLES,
    LCROP,
    DATA_BROADCASTING,
    SERIES,
    CHAPTERS,
}

internal class MobileSettingsHostState {
    var isOpen by mutableStateOf(false)
    var config by mutableStateOf<MobilePlayerSettingsConfig?>(null)
    var subPage by mutableStateOf(MobileSettingsSubPage.MAIN)

    fun close() {
        isOpen = false
        subPage = MobileSettingsSubPage.MAIN
    }
}

internal class MobileCommentOpacity(initial: Float, val save: (Float) -> Unit) {
    var value by mutableFloatStateOf(initial.coerceIn(0f, 1f))
}

internal data class MobilePlayerSettingsConfig(
    val subtitles: Boolean = false,
    val toggleSubtitles: (() -> Unit)? = null,
    val subtitleOptions: List<MobileSettingsOption> = emptyList(),
    val currentSubtitleLabel: String? = null,
    val subtitleStyleLabel: String? = null,
    val onSubtitleStyleCycle: (() -> Unit)? = null,
    val subtitleSizeLabel: String? = null,
    val onSubtitleSizeCycle: (() -> Unit)? = null,
    val subtitleShiftLabel: String? = null,
    val onSubtitleShiftDelta: ((Long) -> Unit)? = null,
    val onSubtitleShiftReset: (() -> Unit)? = null,
    val comments: Boolean = false,
    val toggleComments: (() -> Unit)? = null,
    val commentOpacity: MobileCommentOpacity? = null,
    val audio: AudioMode? = null,
    val toggleAudio: (() -> Unit)? = null,
    val audioOptions: List<MobileSettingsOption> = emptyList(),
    val currentAudioLabel: String? = null,
    val speed: Float? = null,
    val speeds: List<Float> = PLAYBACK_SPEEDS.sorted(),
    val changeSpeed: ((Float) -> Unit)? = null,
    val qualities: List<StreamQuality> = emptyList(),
    val quality: StreamQuality? = null,
    val selectQuality: ((StreamQuality) -> Unit)? = null,
    val sourceOptions: List<MobileSettingsOption> = emptyList(),
    val currentSourceLabel: String? = null,
    val crop: PlayerCropState? = null,
    val cmSkipMode: CmSkipMode? = null,
    val onCmSkipToggle: (() -> Unit)? = null,
    val hdrModeLabel: String? = null,
    val hdrActive: Boolean = false,
    val onHdrToggle: (() -> Unit)? = null,
    val onCapture: (() -> Unit)? = null,
    val onPiP: (() -> Unit)? = null,
    val sleepTimerLabel: String? = null,
    val onSleepTimer: (() -> Unit)? = null,
    val signalInfoVisible: Boolean = false,
    val onSignalInfoToggle: (() -> Unit)? = null,
    val dataBroadcastingAvailable: Boolean = false,
    val dataBroadcastingActive: Boolean = false,
    val onDataBroadcastingToggle: (() -> Unit)? = null,
    val onDataBroadcastingKey: ((String) -> Unit)? = null,
    val isRecording: Boolean = false,
    val isRecordSubmitting: Boolean = false,
    val onRecordToggle: (() -> Unit)? = null,
    val canChasePlayback: Boolean = false,
    val isChaseResolving: Boolean = false,
    val onChasePlayback: (() -> Unit)? = null,
    val chapters: List<ChapterInfo> = emptyList(),
    val onSelectChapter: ((Long) -> Unit)? = null,
    val seriesOptions: List<MobileSettingsOption> = emptyList(),
    val onNextEpisode: (() -> Unit)? = null,
)

private data class QuickTileItem(
    val icon: ImageVector,
    val label: String,
    val active: Boolean = false,
    val highlightColor: Color? = null,
    val enabled: Boolean = true,
    val onClick: () -> Unit,
)

@Composable
internal fun MobilePlayerSettingsPanel(
    config: MobilePlayerSettingsConfig,
    isOverlayDark: Boolean,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    bottomInset: Dp = 0.dp,
    subPage: MobileSettingsSubPage = MobileSettingsSubPage.MAIN,
    onSubPageChange: (MobileSettingsSubPage) -> Unit = {},
) {
    BackHandler(enabled = true) {
        if (subPage != MobileSettingsSubPage.MAIN) {
            onSubPageChange(MobileSettingsSubPage.MAIN)
        } else {
            onClose()
        }
    }

    if (isOverlayDark && subPage == MobileSettingsSubPage.DATA_BROADCASTING) {
        FullscreenDataRemote(config, modifier, onClose, onSettings = { onSubPageChange(MobileSettingsSubPage.MAIN) })
        return
    }

    val isTransparentLCrop = isOverlayDark && subPage == MobileSettingsSubPage.LCROP
    val surfaceBg = if (isOverlayDark) Color.Transparent else MaterialTheme.colorScheme.surface
    val textPrimary = if (isOverlayDark) Color.White else MaterialTheme.colorScheme.onSurface
    val textSecondary = if (isOverlayDark) Color.White.copy(alpha = 0.72f) else MaterialTheme.colorScheme.onSurfaceVariant
    val dividerColor = if (isOverlayDark) Color.White.copy(alpha = 0.12f) else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)
    val tileInactiveBg = when {
        isTransparentLCrop -> Color.White.copy(alpha = 0.15f)
        isOverlayDark -> Color.White.copy(alpha = 0.08f)
        else -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f)
    }
    val tileActiveBg = if (isOverlayDark) MaterialTheme.colorScheme.primary.copy(alpha = 0.30f) else MaterialTheme.colorScheme.primaryContainer
    val tileActiveContent = if (isOverlayDark) Color.White else MaterialTheme.colorScheme.onPrimaryContainer
    val accent = MaterialTheme.colorScheme.primary

    val headerTitle = when (subPage) {
        MobileSettingsSubPage.MAIN -> stringResource(R.string.player_settings)
        MobileSettingsSubPage.QUALITY -> stringResource(R.string.live_menu_quality)
        MobileSettingsSubPage.SOURCE -> stringResource(R.string.live_menu_source)
        MobileSettingsSubPage.SPEED -> stringResource(R.string.mobile_speed)
        MobileSettingsSubPage.AUDIO -> stringResource(R.string.mobile_audio)
        MobileSettingsSubPage.SUBTITLES -> stringResource(R.string.player_subtitle_language)
        MobileSettingsSubPage.LCROP -> stringResource(R.string.player_crop)
        MobileSettingsSubPage.DATA_BROADCASTING -> stringResource(R.string.live_menu_data_broadcast)
        MobileSettingsSubPage.SERIES -> stringResource(R.string.home_series)
        MobileSettingsSubPage.CHAPTERS -> stringResource(R.string.mobile_chapters)
    }

    Column(
        modifier = modifier
            .background(surfaceBg),
    ) {
        // Header bar (supports swipe-down to close in portrait for one-handed ergonomics)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .then(
                    if (!isOverlayDark) {
                        Modifier.pointerInput(onClose) {
                            var dragY = 0f
                            detectVerticalDragGestures(
                                onDragStart = { dragY = 0f },
                                onVerticalDrag = { _, dragAmount -> dragY += dragAmount },
                                onDragEnd = { if (dragY > 48.dp.toPx()) onClose() },
                            )
                        }
                    } else Modifier,
                )
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (subPage != MobileSettingsSubPage.MAIN) {
                IconButton(onClick = { onSubPageChange(MobileSettingsSubPage.MAIN) }, modifier = Modifier.size(40.dp)) {
                    Icon(
                        Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = stringResource(R.string.player_back),
                        tint = textPrimary,
                        modifier = Modifier.size(20.dp),
                    )
                }
            } else {
                Spacer(Modifier.width(12.dp))
            }
            Text(
                text = headerTitle,
                color = textPrimary,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            IconButton(onClick = onClose, modifier = Modifier.size(40.dp)) {
                Icon(
                    Icons.Default.Close,
                    contentDescription = stringResource(R.string.components_close),
                    tint = textSecondary,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
        HorizontalDivider(color = dividerColor)

        AnimatedContent(
            targetState = subPage,
            transitionSpec = {
                if (targetState != MobileSettingsSubPage.MAIN) {
                    (slideInHorizontally(tween(180)) { it / 3 } + fadeIn(tween(160))) togetherWith
                        (slideOutHorizontally(tween(160)) { -it / 4 } + fadeOut(tween(120)))
                } else {
                    (slideInHorizontally(tween(180)) { -it / 3 } + fadeIn(tween(160))) togetherWith
                        (slideOutHorizontally(tween(160)) { it / 4 } + fadeOut(tween(120)))
                }
            },
            label = "mobilePlayerSettingsPage",
            modifier = Modifier.weight(1f).fillMaxWidth(),
        ) { page ->
            val scroll = rememberScrollState()
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(scroll)
                    .padding(bottom = 16.dp + bottomInset),
            ) {
                when (page) {
                    MobileSettingsSubPage.MAIN -> {
                        val quickTiles = buildQuickTiles(config, onClose) { onSubPageChange(it) }
                        if (quickTiles.isNotEmpty()) {
                            QuickTileGrid(
                                tiles = quickTiles,
                                columns = if (isOverlayDark) 3 else 4,
                                tileInactiveBg = tileInactiveBg,
                                tileActiveBg = tileActiveBg,
                                textPrimary = textPrimary,
                                textSecondary = textSecondary,
                                tileActiveContent = tileActiveContent,
                                accent = accent,
                            )
                            HorizontalDivider(
                                color = dividerColor,
                                modifier = Modifier.padding(vertical = 4.dp),
                            )
                        }

                        config.commentOpacity?.let { opacity ->
                            CommentOpacitySlider(opacity, textPrimary, accent)
                        }

                        // Quality
                        if (config.selectQuality != null && config.qualities.isNotEmpty()) {
                            SettingsNavRow(
                                icon = Icons.Default.HighQuality,
                                title = stringResource(R.string.live_menu_quality),
                                value = config.quality?.label.orEmpty(),
                                textPrimary = textPrimary,
                                textSecondary = textSecondary,
                                accent = accent,
                                onClick = { onSubPageChange(MobileSettingsSubPage.QUALITY) },
                            )
                        }

                        // Stream source (Live multi-source)
                        if (config.sourceOptions.size > 1) {
                            SettingsNavRow(
                                icon = Icons.Default.CastConnected,
                                title = stringResource(R.string.live_menu_source),
                                value = config.currentSourceLabel.orEmpty(),
                                textPrimary = textPrimary,
                                textSecondary = textSecondary,
                                accent = accent,
                                onClick = { onSubPageChange(MobileSettingsSubPage.SOURCE) },
                            )
                        }

                        // Playback speed
                        if (config.speed != null && config.changeSpeed != null) {
                            SettingsNavRow(
                                icon = Icons.Default.Speed,
                                title = stringResource(R.string.mobile_speed),
                                value = formatSpeed(config.speed),
                                textPrimary = textPrimary,
                                textSecondary = textSecondary,
                                accent = accent,
                                onClick = { onSubPageChange(MobileSettingsSubPage.SPEED) },
                            )
                        }

                        // Audio (multi-track or Main/Sub toggle)
                        if (config.audioOptions.size > 1) {
                            SettingsNavRow(
                                icon = Icons.Default.Audiotrack,
                                title = stringResource(R.string.mobile_audio),
                                value = config.currentAudioLabel.orEmpty(),
                                textPrimary = textPrimary,
                                textSecondary = textSecondary,
                                accent = accent,
                                onClick = { onSubPageChange(MobileSettingsSubPage.AUDIO) },
                            )
                        } else if (config.audio != null && config.toggleAudio != null) {
                            val audioLabel = stringResource(
                                if (config.audio == AudioMode.MAIN) R.string.live_menu_main_audio
                                else R.string.live_menu_secondary_audio,
                            )
                            SettingsActionRow(
                                icon = Icons.Default.Audiotrack,
                                title = stringResource(R.string.mobile_audio),
                                value = audioLabel,
                                textPrimary = textPrimary,
                                textSecondary = textSecondary,
                                valueColor = accent,
                                onClick = config.toggleAudio,
                            )
                        }

                        // Subtitle track / language / appearance selector
                        if (config.subtitleOptions.isNotEmpty() || config.onSubtitleStyleCycle != null || config.onSubtitleSizeCycle != null) {
                            SettingsNavRow(
                                icon = Icons.Default.Translate,
                                title = stringResource(R.string.player_subtitle_language),
                                value = config.currentSubtitleLabel.orEmpty(),
                                textPrimary = textPrimary,
                                textSecondary = textSecondary,
                                accent = accent,
                                onClick = { onSubPageChange(MobileSettingsSubPage.SUBTITLES) },
                            )
                        }

                        // CM Skip (Recorded)
                        if (config.cmSkipMode != null && config.onCmSkipToggle != null) {
                            SettingsActionRow(
                                icon = Icons.Default.FastForward,
                                title = stringResource(R.string.video_library_f0881e3f0752),
                                value = stringResource(config.cmSkipMode.displayLabel),
                                textPrimary = textPrimary,
                                textSecondary = textSecondary,
                                valueColor = if (config.cmSkipMode != CmSkipMode.OFF) accent else textSecondary,
                                onClick = config.onCmSkipToggle,
                            )
                        }

                        // L-Crop fine-tuning
                        if (config.crop != null) {
                            val crop = config.crop
                            val cropSummary = if (crop.isEnabled) {
                                stringResource(R.string.player_crop_zoom, crop.zoomPercent.roundToInt())
                            } else {
                                stringResource(R.string.player_sleep_timer_off)
                            }
                            SettingsNavRow(
                                icon = Icons.Default.Crop,
                                title = stringResource(R.string.player_crop),
                                value = cropSummary,
                                textPrimary = textPrimary,
                                textSecondary = textSecondary,
                                accent = if (crop.isEnabled) accent else textSecondary,
                                onClick = { onSubPageChange(MobileSettingsSubPage.LCROP) },
                            )
                        }

                        // HDR -> SDR tone mapping
                        if (config.hdrModeLabel != null && config.onHdrToggle != null) {
                            SettingsActionRow(
                                icon = Icons.Default.Tune,
                                title = stringResource(R.string.live_menu_hdr_display),
                                value = config.hdrModeLabel,
                                textPrimary = textPrimary,
                                textSecondary = textSecondary,
                                valueColor = if (config.hdrActive) accent else textSecondary,
                                onClick = config.onHdrToggle,
                            )
                        }

                        // Series / Episode quick switcher (fullscreen)
                        if (isOverlayDark && config.seriesOptions.isNotEmpty()) {
                            SettingsNavRow(
                                icon = Icons.Default.VideoLibrary,
                                title = stringResource(R.string.home_series),
                                value = config.seriesOptions.size.toString(),
                                textPrimary = textPrimary,
                                textSecondary = textSecondary,
                                accent = accent,
                                onClick = { onSubPageChange(MobileSettingsSubPage.SERIES) },
                            )
                        }

                        // Chapters (SMB / chaptered media)
                        if (config.chapters.isNotEmpty() && config.onSelectChapter != null) {
                            SettingsNavRow(
                                icon = Icons.Default.List,
                                title = stringResource(R.string.mobile_chapters),
                                value = config.chapters.size.toString(),
                                textPrimary = textPrimary,
                                textSecondary = textSecondary,
                                accent = textSecondary,
                                onClick = { onSubPageChange(MobileSettingsSubPage.CHAPTERS) },
                            )
                        }

                        // Live Chase Playback
                        if (config.isRecording && config.onChasePlayback != null) {
                            SettingsActionRow(
                                icon = Icons.Default.PlayCircle,
                                title = stringResource(R.string.live_menu_chase_playback),
                                value = stringResource(
                                    if (config.isChaseResolving) R.string.live_menu_checking_recording
                                    else if (config.canChasePlayback) R.string.live_menu_play_recording
                                    else R.string.live_menu_check_recording,
                                ),
                                textPrimary = textPrimary,
                                textSecondary = textSecondary,
                                valueColor = accent,
                                onClick = {
                                    if (!config.isChaseResolving) {
                                        config.onChasePlayback.invoke()
                                        onClose()
                                    }
                                },
                            )
                        }

                        // Next Episode
                        if (config.onNextEpisode != null) {
                            SettingsActionRow(
                                icon = Icons.Default.SkipNext,
                                title = stringResource(R.string.home_ui_14),
                                value = "",
                                textPrimary = textPrimary,
                                textSecondary = textSecondary,
                                valueColor = accent,
                                onClick = {
                                    onClose()
                                    config.onNextEpisode.invoke()
                                },
                            )
                        }
                    }

                    MobileSettingsSubPage.QUALITY -> {
                        config.qualities.forEach { option ->
                            val selected = config.quality?.value == option.value
                            OptionSelectRow(
                                label = option.label,
                                subtitle = null,
                                selected = selected,
                                textPrimary = textPrimary,
                                textSecondary = textSecondary,
                                accent = accent,
                                activeBg = tileActiveBg,
                                onClick = {
                                    config.selectQuality?.invoke(option)
                                    onSubPageChange(MobileSettingsSubPage.MAIN)
                                },
                            )
                        }
                    }

                    MobileSettingsSubPage.SOURCE -> {
                        config.sourceOptions.forEach { option ->
                            OptionSelectRow(
                                label = option.label,
                                subtitle = option.subtitle,
                                selected = option.selected,
                                textPrimary = textPrimary,
                                textSecondary = textSecondary,
                                accent = accent,
                                activeBg = tileActiveBg,
                                onClick = {
                                    option.onSelect()
                                    onSubPageChange(MobileSettingsSubPage.MAIN)
                                },
                            )
                        }
                    }

                    MobileSettingsSubPage.SPEED -> {
                        val currentSpeed = config.speed ?: 1.0f
                        SpeedSubPage(
                            currentSpeed = currentSpeed,
                            speeds = config.speeds,
                            tileInactiveBg = tileInactiveBg,
                            tileActiveBg = tileActiveBg,
                            textPrimary = textPrimary,
                            tileActiveContent = tileActiveContent,
                            accent = accent,
                            onSelect = { chosen -> config.changeSpeed?.invoke(chosen) },
                        )
                    }

                    MobileSettingsSubPage.AUDIO -> {
                        config.audioOptions.forEach { option ->
                            OptionSelectRow(
                                label = option.label,
                                subtitle = option.subtitle,
                                selected = option.selected,
                                textPrimary = textPrimary,
                                textSecondary = textSecondary,
                                accent = accent,
                                activeBg = tileActiveBg,
                                onClick = {
                                    option.onSelect()
                                    onSubPageChange(MobileSettingsSubPage.MAIN)
                                },
                            )
                        }
                    }

                    MobileSettingsSubPage.SUBTITLES -> {
                        config.subtitleOptions.forEach { option ->
                            OptionSelectRow(
                                label = option.label,
                                subtitle = option.subtitle,
                                selected = option.selected,
                                textPrimary = textPrimary,
                                textSecondary = textSecondary,
                                accent = accent,
                                activeBg = tileActiveBg,
                                onClick = {
                                    option.onSelect()
                                    onSubPageChange(MobileSettingsSubPage.MAIN)
                                },
                            )
                        }
                        if (config.onSubtitleStyleCycle != null || config.onSubtitleSizeCycle != null || config.onSubtitleShiftDelta != null) {
                            if (config.subtitleOptions.isNotEmpty()) {
                                HorizontalDivider(color = dividerColor, modifier = Modifier.padding(vertical = 4.dp))
                            }
                            if (config.onSubtitleStyleCycle != null) {
                                SettingsActionRow(
                                    icon = Icons.Default.Palette,
                                    title = stringResource(R.string.video_subtitle_style, config.subtitleStyleLabel.orEmpty()),
                                    value = "",
                                    textPrimary = textPrimary,
                                    textSecondary = textSecondary,
                                    valueColor = accent,
                                    onClick = config.onSubtitleStyleCycle,
                                )
                            }
                            if (config.onSubtitleSizeCycle != null) {
                                SettingsActionRow(
                                    icon = Icons.Default.FormatSize,
                                    title = stringResource(R.string.video_subtitle_size, config.subtitleSizeLabel.orEmpty()),
                                    value = "",
                                    textPrimary = textPrimary,
                                    textSecondary = textSecondary,
                                    valueColor = accent,
                                    onClick = config.onSubtitleSizeCycle,
                                )
                            }
                            if (config.onSubtitleShiftDelta != null) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Icon(Icons.Default.Timer, contentDescription = null, tint = textSecondary, modifier = Modifier.size(20.dp))
                                    Text(
                                        text = stringResource(R.string.video_subtitle_adjust, config.subtitleShiftLabel ?: "0.0s"),
                                        color = textPrimary,
                                        style = MaterialTheme.typography.bodyMedium,
                                        modifier = Modifier.weight(1f),
                                    )
                                    OutlinedButton(
                                        onClick = { config.onSubtitleShiftDelta.invoke(-500L) },
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                                        modifier = Modifier.height(34.dp),
                                    ) { Text("-0.5s", fontSize = 12.sp, color = textPrimary) }
                                    if (config.onSubtitleShiftReset != null) {
                                        OutlinedButton(
                                            onClick = config.onSubtitleShiftReset,
                                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                                            modifier = Modifier.height(34.dp),
                                        ) { Text("0", fontSize = 12.sp, color = textSecondary) }
                                    }
                                    OutlinedButton(
                                        onClick = { config.onSubtitleShiftDelta.invoke(500L) },
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                                        modifier = Modifier.height(34.dp),
                                    ) { Text("+0.5s", fontSize = 12.sp, color = textPrimary) }
                                }
                            }
                        }
                    }

                    MobileSettingsSubPage.LCROP -> {
                        config.crop?.let { crop ->
                            LCropSubPage(
                                crop = crop,
                                tileInactiveBg = tileInactiveBg,
                                tileActiveBg = tileActiveBg,
                                textPrimary = textPrimary,
                                textSecondary = textSecondary,
                                tileActiveContent = tileActiveContent,
                                accent = accent,
                            )
                        }
                    }

                    MobileSettingsSubPage.DATA_BROADCASTING -> {
                        DataBroadcastingSubPage(
                            available = config.dataBroadcastingAvailable,
                            active = config.dataBroadcastingActive,
                            tileInactiveBg = tileInactiveBg,
                            textPrimary = textPrimary,
                            textSecondary = textSecondary,
                            accent = accent,
                            onKey = { key ->
                                if (config.onDataBroadcastingKey != null) {
                                    config.onDataBroadcastingKey.invoke(key)
                                } else if (key == "data") {
                                    config.onDataBroadcastingToggle?.invoke()
                                }
                            },
                        )
                    }

                    MobileSettingsSubPage.SERIES -> {
                        config.seriesOptions.forEach { option ->
                            OptionSelectRow(
                                label = option.label,
                                subtitle = option.subtitle,
                                selected = option.selected,
                                textPrimary = textPrimary,
                                textSecondary = textSecondary,
                                accent = accent,
                                activeBg = tileActiveBg,
                                onClick = {
                                    option.onSelect()
                                    onClose()
                                },
                            )
                        }
                    }

                    MobileSettingsSubPage.CHAPTERS -> {
                        config.chapters.forEach { chapter ->
                            OptionSelectRow(
                                label = chapter.label,
                                subtitle = DateUtils.formatElapsedTime(chapter.startTimeMs / 1000L),
                                selected = false,
                                textPrimary = textPrimary,
                                textSecondary = textSecondary,
                                accent = accent,
                                activeBg = tileActiveBg,
                                onClick = {
                                    config.onSelectChapter?.invoke(chapter.startTimeMs)
                                    onClose()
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
private fun CommentOpacitySlider(opacity: MobileCommentOpacity, textPrimary: Color, accent: Color) {
    val label = stringResource(R.string.appstrings_settings_input_comment_opacity)
    var dragPercent by remember(opacity) { mutableStateOf<Int?>(null) }
    val percent = dragPercent ?: (opacity.value * 100).roundToInt()
    // Only the renderer is throttled; the thumb and percentage follow every touch.
    LaunchedEffect(opacity) {
        snapshotFlow { dragPercent }.collect { preview ->
            if (preview != null) {
                opacity.value = preview / 100f
                delay(50)
            }
        }
    }
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(label, Modifier.weight(1f), color = textPrimary, style = MaterialTheme.typography.bodyMedium)
            Text("$percent%", color = accent, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium)
        }
        Slider(
            value = percent.toFloat(),
            onValueChange = { dragPercent = it.roundToInt() },
            onValueChangeFinished = {
                dragPercent?.let {
                    opacity.value = it / 100f
                    dragPercent = null
                    opacity.save(opacity.value)
                }
            },
            valueRange = 0f..100f,
            modifier = Modifier.fillMaxWidth().semantics { contentDescription = label },
        )
    }
}

@Composable
private fun buildQuickTiles(
    config: MobilePlayerSettingsConfig,
    onClose: () -> Unit,
    onOpenSubPage: (MobileSettingsSubPage) -> Unit,
): List<QuickTileItem> {
    val list = mutableListOf<QuickTileItem>()
    if (config.toggleSubtitles != null) {
        list += QuickTileItem(
            icon = Icons.Default.ClosedCaption,
            label = stringResource(R.string.player_subtitles),
            active = config.subtitles,
            onClick = config.toggleSubtitles,
        )
    }
    if (config.toggleComments != null) {
        list += QuickTileItem(
            icon = Icons.Default.ChatBubble,
            label = stringResource(R.string.player_comments),
            active = config.comments,
            onClick = config.toggleComments,
        )
    }
    if (config.crop != null) {
        val crop = config.crop
        list += QuickTileItem(
            icon = Icons.Default.Crop,
            label = stringResource(R.string.player_crop),
            active = crop.isEnabled,
            onClick = {
                if (!crop.isEnabled && crop.zoomPercent <= 100f) {
                    crop.isEnabled = true
                    crop.zoomPercent = 120f
                }
                onOpenSubPage(MobileSettingsSubPage.LCROP)
            },
        )
    }
    if (config.onCapture != null) {
        val haptic = LocalHapticFeedback.current
        list += QuickTileItem(
            icon = Icons.Default.CameraAlt,
            label = stringResource(R.string.player_capture),
            active = false,
            onClick = {
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                config.onCapture.invoke()
            },
        )
    }
    if (config.onPiP != null) {
        list += QuickTileItem(
            icon = Icons.Default.PictureInPictureAlt,
            label = stringResource(R.string.player_small_screen),
            active = false,
            onClick = {
                onClose()
                config.onPiP.invoke()
            },
        )
    }
    if (config.onSleepTimer != null) {
        list += QuickTileItem(
            icon = Icons.Default.Bedtime,
            label = config.sleepTimerLabel ?: stringResource(R.string.player_sleep_timer_title),
            active = config.sleepTimerLabel != null,
            onClick = config.onSleepTimer,
        )
    }
    if (config.onRecordToggle != null) {
        list += QuickTileItem(
            icon = if (config.isRecording) Icons.Default.StopCircle else Icons.Default.RadioButtonChecked,
            label = stringResource(
                if (config.isRecording) R.string.live_menu_stop_recording
                else R.string.live_menu_start_recording,
            ),
            active = config.isRecording,
            highlightColor = if (config.isRecording) Color(0xFFFF5252) else null,
            enabled = !config.isRecordSubmitting,
            onClick = config.onRecordToggle,
        )
    }
    if (config.onSignalInfoToggle != null) {
        list += QuickTileItem(
            icon = Icons.Default.Info,
            label = stringResource(R.string.live_menu_signal_info),
            active = config.signalInfoVisible,
            onClick = config.onSignalInfoToggle,
        )
    }
    if (config.dataBroadcastingAvailable && (config.onDataBroadcastingToggle != null || config.onDataBroadcastingKey != null)) {
        list += QuickTileItem(
            icon = ImageVector.vectorResource(R.drawable.ic_data_broadcasting),
            label = stringResource(R.string.live_menu_data_broadcast),
            active = config.dataBroadcastingActive,
            onClick = {
                if (!config.dataBroadcastingActive) {
                    if (config.onDataBroadcastingKey != null) {
                        config.onDataBroadcastingKey.invoke("data")
                    } else {
                        config.onDataBroadcastingToggle?.invoke()
                    }
                }
                onOpenSubPage(MobileSettingsSubPage.DATA_BROADCASTING)
            },
        )
    }
    return list
}

@Composable
private fun QuickTileGrid(
    tiles: List<QuickTileItem>,
    columns: Int,
    tileInactiveBg: Color,
    tileActiveBg: Color,
    textPrimary: Color,
    textSecondary: Color,
    tileActiveContent: Color,
    accent: Color,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        tiles.chunked(columns).forEach { rowItems ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                rowItems.forEach { item ->
                    val bg = when {
                        item.highlightColor != null -> item.highlightColor.copy(alpha = 0.22f)
                        item.active -> tileActiveBg
                        else -> tileInactiveBg
                    }
                    val contentColor = when {
                        !item.enabled -> textSecondary.copy(alpha = 0.45f)
                        item.highlightColor != null -> item.highlightColor
                        item.active -> tileActiveContent
                        else -> textPrimary
                    }
                    val border = if (item.active) {
                        BorderStroke(1.dp, (item.highlightColor ?: accent).copy(alpha = 0.65f))
                    } else null
                    Surface(
                        onClick = item.onClick,
                        enabled = item.enabled,
                        shape = RoundedCornerShape(10.dp),
                        color = bg,
                        border = border,
                        modifier = Modifier.weight(1f).height(62.dp),
                    ) {
                        Column(
                            modifier = Modifier.fillMaxSize().padding(horizontal = 4.dp, vertical = 6.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                        ) {
                            Icon(
                                item.icon,
                                contentDescription = item.label,
                                tint = contentColor,
                                modifier = Modifier.size(20.dp),
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = item.label,
                                color = contentColor,
                                fontSize = 11.sp,
                                fontWeight = if (item.active) FontWeight.SemiBold else FontWeight.Normal,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
                repeat(columns - rowItems.size) {
                    Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun SettingsNavRow(
    icon: ImageVector,
    title: String,
    value: String,
    textPrimary: Color,
    textSecondary: Color,
    accent: Color,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .heightIn(min = 50.dp)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = textSecondary, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(14.dp))
        Text(
            text = title,
            color = textPrimary,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (value.isNotBlank()) {
            Spacer(Modifier.width(8.dp))
            Text(
                text = value,
                color = accent,
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.widthIn(max = 140.dp),
            )
        }
        Spacer(Modifier.width(4.dp))
        Icon(
            Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = null,
            tint = textSecondary,
            modifier = Modifier.size(18.dp),
        )
    }
}

@Composable
private fun SettingsActionRow(
    icon: ImageVector,
    title: String,
    value: String,
    textPrimary: Color,
    textSecondary: Color,
    valueColor: Color,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .heightIn(min = 50.dp)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = textSecondary, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(14.dp))
        Text(
            text = title,
            color = textPrimary,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (value.isNotBlank()) {
            Spacer(Modifier.width(8.dp))
            Text(
                text = value,
                color = valueColor,
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.widthIn(max = 140.dp),
            )
        }
    }
}

@Composable
private fun OptionSelectRow(
    label: String,
    subtitle: String?,
    selected: Boolean,
    textPrimary: Color,
    textSecondary: Color,
    accent: Color,
    activeBg: Color,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 2.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(if (selected) activeBg else Color.Transparent)
            .clickable(onClick = onClick)
            .heightIn(min = 46.dp)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                text = label,
                color = if (selected) accent else textPrimary,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    color = textSecondary,
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (selected) {
            Spacer(Modifier.width(8.dp))
            Icon(Icons.Default.Check, contentDescription = null, tint = accent, modifier = Modifier.size(18.dp))
        }
    }
}

@Composable
private fun SpeedSubPage(
    currentSpeed: Float,
    speeds: List<Float>,
    tileInactiveBg: Color,
    tileActiveBg: Color,
    textPrimary: Color,
    tileActiveContent: Color,
    accent: Color,
    onSelect: (Float) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        speeds.chunked(3).forEach { row ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                row.forEach { spd ->
                    val selected = kotlin.math.abs(currentSpeed - spd) < 0.01f
                    Surface(
                        onClick = { onSelect(spd) },
                        shape = RoundedCornerShape(10.dp),
                        color = if (selected) tileActiveBg else tileInactiveBg,
                        border = if (selected) BorderStroke(1.dp, accent.copy(alpha = 0.7f)) else null,
                        modifier = Modifier.weight(1f).height(44.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                text = formatSpeed(spd),
                                color = if (selected) tileActiveContent else textPrimary,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            )
                        }
                    }
                }
                repeat(3 - row.size) {
                    Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun LCropSubPage(
    crop: PlayerCropState,
    tileInactiveBg: Color,
    tileActiveBg: Color,
    textPrimary: Color,
    textSecondary: Color,
    tileActiveContent: Color,
    accent: Color,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.player_crop),
                color = textPrimary,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.weight(1f),
            )
            Switch(
                checked = crop.isEnabled,
                onCheckedChange = { enabled ->
                    crop.isEnabled = enabled
                    if (enabled && crop.zoomPercent <= 100f) {
                        crop.zoomPercent = 120f
                    } else if (!enabled) {
                        crop.reset()
                    }
                },
            )
        }

        // Preset zoom chips
        val presets = listOf(100f, 115f, 120f, 130f, 150f)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            presets.forEach { preset ->
                val selected = crop.isEnabled && kotlin.math.abs(crop.zoomPercent - preset) < 1.5f
                Surface(
                    onClick = {
                        crop.isEnabled = preset > 100f
                        crop.zoomPercent = preset
                    },
                    shape = RoundedCornerShape(8.dp),
                    color = if (selected) tileActiveBg else tileInactiveBg,
                    border = if (selected) BorderStroke(1.dp, accent.copy(alpha = 0.7f)) else null,
                    modifier = Modifier.weight(1f).height(34.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            text = "${preset.toInt()}%",
                            color = if (selected) tileActiveContent else textPrimary,
                            fontSize = 11.5.sp,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                        )
                    }
                }
            }
        }

        // Zoom slider
        Column {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(stringResource(R.string.player_crop_zoom_label), color = textSecondary, style = MaterialTheme.typography.labelMedium)
                Text("${crop.zoomPercent.roundToInt()}%", color = textPrimary, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
            }
            Slider(
                value = crop.zoomPercent.coerceIn(100f, 200f),
                onValueChange = {
                    crop.zoomPercent = it
                    crop.isEnabled = it > 100.5f || crop.xPercent != 0f || crop.yPercent != 0f
                },
                valueRange = 100f..200f,
            )
        }

        // Origin corners
        val origins = listOf(
            PlayerZoomOrigin.TopLeft to R.string.player_crop_top_left,
            PlayerZoomOrigin.TopRight to R.string.player_crop_top_right,
            PlayerZoomOrigin.BottomLeft to R.string.player_crop_bottom_left,
            PlayerZoomOrigin.BottomRight to R.string.player_crop_bottom_right,
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            origins.forEach { (origin, labelRes) ->
                val selected = crop.origin == origin
                Surface(
                    onClick = {
                        crop.origin = origin
                        if (!crop.isEnabled && crop.zoomPercent <= 100f) {
                            crop.isEnabled = true
                            crop.zoomPercent = 120f
                        }
                    },
                    shape = RoundedCornerShape(8.dp),
                    color = if (selected) tileActiveBg else tileInactiveBg,
                    border = if (selected) BorderStroke(1.dp, accent.copy(alpha = 0.7f)) else null,
                    modifier = Modifier.weight(1f).height(34.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            text = stringResource(labelRes),
                            color = if (selected) tileActiveContent else textPrimary,
                            fontSize = 11.5.sp,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                        )
                    }
                }
            }
        }

        // X / Y position fine-tune
        Column {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("X", color = textSecondary, style = MaterialTheme.typography.labelMedium)
                Text("${crop.xPercent.roundToInt()}%", color = textPrimary, style = MaterialTheme.typography.labelMedium)
            }
            Slider(
                value = crop.xPercent.coerceIn(-50f, 50f),
                onValueChange = {
                    crop.xPercent = it
                    if (it != 0f) crop.isEnabled = true
                },
                valueRange = -50f..50f,
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Y", color = textSecondary, style = MaterialTheme.typography.labelMedium)
                Text("${crop.yPercent.roundToInt()}%", color = textPrimary, style = MaterialTheme.typography.labelMedium)
            }
            Slider(
                value = crop.yPercent.coerceIn(-50f, 50f),
                onValueChange = {
                    crop.yPercent = it
                    if (it != 0f) crop.isEnabled = true
                },
                valueRange = -50f..50f,
            )
        }

        // Reset button
        OutlinedButton(
            onClick = {
                crop.reset()
                crop.isEnabled = false
            },
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(10.dp),
        ) {
            Text(stringResource(R.string.player_crop_reset), color = textPrimary)
        }
    }
}

private val dataColorKeys = listOf(
    Triple("blue", R.string.player_key_blue, Color(0xFF348FF2)),
    Triple("red", R.string.player_key_red, Color(0xFFEF5147)),
    Triple("green", R.string.player_key_green, Color(0xFF4AB861)),
    Triple("yellow", R.string.player_key_yellow, Color(0xFFFBC02D)),
)

/** Keep the remote in the space beside the picture. Numbers replace the D-pad in place. */
@Composable
private fun FullscreenDataRemote(
    config: MobilePlayerSettingsConfig,
    modifier: Modifier,
    onClose: () -> Unit,
    onSettings: () -> Unit,
) {
    var numbers by remember { mutableStateOf(false) }
    val haptic = LocalHapticFeedback.current
    fun send(key: String) {
        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        if (config.onDataBroadcastingKey != null) config.onDataBroadcastingKey.invoke(key)
        else if (key == "data") config.onDataBroadcastingToggle?.invoke()
    }
    BackHandler { if (numbers) numbers = false else onClose() }
    val keyColor = Color.White.copy(alpha = 0.13f)
    val dIcon = ImageVector.vectorResource(R.drawable.ic_data_broadcasting)
    Box(modifier, contentAlignment = Alignment.Center) {
        Column(
            modifier = Modifier.widthIn(max = 184.dp).heightIn(max = 386.dp).fillMaxSize().padding(6.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            @Composable
            fun RowScope.key(
                label: String,
                icon: ImageVector? = null,
                background: Color = keyColor,
                tint: Color = Color.White,
                action: () -> Unit,
            ) {
                Box(
                    modifier = Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(14.dp))
                        .background(background).clickable(onClick = action),
                    contentAlignment = Alignment.Center,
                ) {
                    if (icon != null) Icon(icon, label, tint = tint, modifier = Modifier.size(25.dp))
                    else Text(label, color = tint, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, maxLines = 1)
                }
            }
            Row(Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                key(stringResource(R.string.player_settings), Icons.Default.Settings, Color.Transparent, action = onSettings)
                key(stringResource(R.string.live_menu_data_broadcast), dIcon,
                    if (config.dataBroadcastingActive) Color.White else keyColor,
                    if (config.dataBroadcastingActive) Color.Black else Color.White) { send("data") }
                key(stringResource(R.string.components_close), Icons.Default.Close, Color.Transparent, action = onClose)
            }
            // Only the color mark is narrow; the entire column is a touch target.
            Row(Modifier.fillMaxWidth().weight(1f)) {
                dataColorKeys.forEach { (wireKey, label, color) ->
                    Column(
                        Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(8.dp)).clickable { send(wireKey) },
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterVertically),
                    ) {
                        Box(Modifier.fillMaxWidth(0.68f).height(6.dp).background(color, RoundedCornerShape(3.dp)))
                        Text(stringResource(label), fontSize = 12.sp, color = Color.White, maxLines = 1)
                    }
                }
            }
            repeat(3) { row ->
                Row(Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (numbers) {
                        repeat(3) { column ->
                            val digit = (row * 3 + column + 1).toString()
                            key(digit) { send(digit) }
                        }
                    } else if (row == 1) {
                        key(stringResource(R.string.output_left), Icons.Default.KeyboardArrowLeft) { send("left") }
                        key(stringResource(R.string.epg_confirm), background = Color.White.copy(alpha = 0.30f)) { send("enter") }
                        key(stringResource(R.string.output_right), Icons.Default.KeyboardArrowRight) { send("right") }
                    } else {
                        Spacer(Modifier.weight(1f))
                        if (row == 0) key(stringResource(R.string.output_up), Icons.Default.KeyboardArrowUp) { send("up") }
                        else key(stringResource(R.string.output_down), Icons.Default.KeyboardArrowDown) { send("down") }
                        Spacer(Modifier.weight(1f))
                    }
                }
            }
            Row(Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                key(stringResource(R.string.player_back), Icons.AutoMirrored.Filled.ArrowBack) { send("back") }
                if (numbers) key("0") { send("0") }
                if (numbers) key(stringResource(R.string.output_dpad), Icons.Default.Add) { numbers = false }
                else key("123") { numbers = true }
            }
        }
    }
}

/**
 * Mobile-dedicated data broadcasting remote modelled after HonomiTV Web's RemoteDeviceDialog:
 * `d` toggle button, 4 color keys (青/赤/緑/黄), 3x3 D-pad (上/左/決定/右/下), and `戻る`.
 */
@Composable
private fun DataBroadcastingSubPage(
    available: Boolean,
    active: Boolean,
    tileInactiveBg: Color,
    textPrimary: Color,
    textSecondary: Color,
    accent: Color,
    onKey: (String) -> Unit,
) {
    val haptic = LocalHapticFeedback.current
    var showNumpad by remember { mutableStateOf(false) }
    val sendKey: (String) -> Unit = { key ->
        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        onKey(key)
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        // Header status + d button
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = stringResource(R.string.live_menu_data_broadcast),
                    color = textPrimary,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                )
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = if (active) accent.copy(alpha = 0.22f) else tileInactiveBg,
                ) {
                    Text(
                        text = if (active) "表示中" else stringResource(R.string.player_sleep_timer_off),
                        color = if (active) accent else textSecondary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                    )
                }
            }
            Surface(
                onClick = { sendKey("data") },
                enabled = available,
                shape = RoundedCornerShape(10.dp),
                color = if (active) accent else tileInactiveBg,
                border = if (!active) BorderStroke(1.dp, accent.copy(alpha = 0.45f)) else null,
                modifier = Modifier.height(38.dp).widthIn(min = 54.dp),
            ) {
                Box(
                    modifier = Modifier.padding(horizontal = 16.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = stringResource(R.string.player_key_data),
                        color = if (active) MaterialTheme.colorScheme.onPrimary else accent,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        }

        // 4 Color keys (Blue / Red / Green / Yellow)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            dataColorKeys.forEach { (wireKey, labelRes, color) ->
                val isYellow = wireKey == "yellow"
                Surface(
                    onClick = { sendKey(wireKey) },
                    enabled = available,
                    shape = RoundedCornerShape(10.dp),
                    color = color.copy(alpha = if (available) 0.90f else 0.35f),
                    modifier = Modifier.weight(1f).height(42.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            text = stringResource(labelRes),
                            color = if (isYellow) Color(0xFF1A1A1A) else Color.White,
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
            }
        }

        // 3x3 D-pad + Back button
        val dpadCellSize = 52.dp
        val dpadGap = 8.dp
        val dpad = @Composable {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(dpadGap),
            ) {
                // Up
                Surface(
                    onClick = { sendKey("up") },
                    enabled = available,
                    shape = RoundedCornerShape(12.dp),
                    color = tileInactiveBg,
                    modifier = Modifier.size(dpadCellSize),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(Icons.Default.KeyboardArrowUp, contentDescription = "上", tint = textPrimary)
                    }
                }
                // Left / Enter / Right
                Row(
                    horizontalArrangement = Arrangement.spacedBy(dpadGap),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Surface(
                        onClick = { sendKey("left") },
                        enabled = available,
                        shape = RoundedCornerShape(12.dp),
                        color = tileInactiveBg,
                        modifier = Modifier.size(dpadCellSize),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(Icons.Default.KeyboardArrowLeft, contentDescription = "左", tint = textPrimary)
                        }
                    }
                    Surface(
                        onClick = { sendKey("enter") },
                        enabled = available,
                        shape = RoundedCornerShape(12.dp),
                        color = accent.copy(alpha = 0.24f),
                        border = BorderStroke(1.dp, accent.copy(alpha = 0.65f)),
                        modifier = Modifier.size(dpadCellSize),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                text = "決定",
                                color = textPrimary,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }
                    Surface(
                        onClick = { sendKey("right") },
                        enabled = available,
                        shape = RoundedCornerShape(12.dp),
                        color = tileInactiveBg,
                        modifier = Modifier.size(dpadCellSize),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(Icons.Default.KeyboardArrowRight, contentDescription = "右", tint = textPrimary)
                        }
                    }
                }
                // Down
                Surface(
                    onClick = { sendKey("down") },
                    enabled = available,
                    shape = RoundedCornerShape(12.dp),
                    color = tileInactiveBg,
                    modifier = Modifier.size(dpadCellSize),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(Icons.Default.KeyboardArrowDown, contentDescription = "下", tint = textPrimary)
                    }
                }
            }
        }
        val backButton = @Composable {
            OutlinedButton(
                onClick = { sendKey("back") },
                enabled = available,
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.height(44.dp),
            ) {
                Icon(
                    Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = null,
                    tint = textPrimary,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(Modifier.width(6.dp))
                Text(stringResource(R.string.player_back), color = textPrimary, fontWeight = FontWeight.Medium)
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(20.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            dpad()
            backButton()
        }

        // Collapsible numeric keypad (0-9) for interactive quiz/voting BML pages
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
                .clickable { showNumpad = !showNumpad }
                .padding(vertical = 6.dp, horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = "数字キー (0–9)",
                color = textSecondary,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Medium,
            )
            Icon(
                if (showNumpad) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                contentDescription = null,
                tint = textSecondary,
                modifier = Modifier.size(18.dp),
            )
        }
        if (showNumpad) {
            val rows = listOf(
                listOf("1", "2", "3", "4"),
                listOf("5", "6", "7", "8"),
                listOf("9", "0"),
            )
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                rows.forEach { digits ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        digits.forEach { d ->
                            Surface(
                                onClick = { sendKey(d) },
                                enabled = available,
                                shape = RoundedCornerShape(8.dp),
                                color = tileInactiveBg,
                                modifier = Modifier.weight(1f).height(38.dp),
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(d, color = textPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                                }
                            }
                        }
                        repeat(4 - digits.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
        }
    }
}

private fun formatSpeed(speed: Float): String {
    val text = if (speed == speed.toInt().toFloat()) "${speed.toInt()}.0" else speed.toString()
    return "${text}×"
}
