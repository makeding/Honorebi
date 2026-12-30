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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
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
import kotlin.math.roundToInt

internal data class MobileSettingsOption(
    val id: String,
    val label: String,
    val subtitle: String? = null,
    val selected: Boolean = false,
    val onSelect: () -> Unit,
)

internal class MobileSettingsHostState {
    var isOpen by mutableStateOf(false)
    var config by mutableStateOf<MobilePlayerSettingsConfig?>(null)

    fun close() {
        isOpen = false
    }
}

internal data class MobilePlayerSettingsConfig(
    val subtitles: Boolean = false,
    val toggleSubtitles: (() -> Unit)? = null,
    val subtitleOptions: List<MobileSettingsOption> = emptyList(),
    val currentSubtitleLabel: String? = null,
    val comments: Boolean = false,
    val toggleComments: (() -> Unit)? = null,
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
    val isRecording: Boolean = false,
    val isRecordSubmitting: Boolean = false,
    val onRecordToggle: (() -> Unit)? = null,
    val canChasePlayback: Boolean = false,
    val isChaseResolving: Boolean = false,
    val onChasePlayback: (() -> Unit)? = null,
    val chapters: List<ChapterInfo> = emptyList(),
    val onSelectChapter: ((Long) -> Unit)? = null,
    val onNextEpisode: (() -> Unit)? = null,
)

private enum class SettingsSubPage {
    MAIN,
    QUALITY,
    SOURCE,
    SPEED,
    AUDIO,
    SUBTITLES,
    LCROP,
    CHAPTERS,
}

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
) {
    var subPage by remember { mutableStateOf(SettingsSubPage.MAIN) }

    BackHandler(enabled = true) {
        if (subPage != SettingsSubPage.MAIN) {
            subPage = SettingsSubPage.MAIN
        } else {
            onClose()
        }
    }

    val surfaceBg = if (isOverlayDark) Color(0xFF14161A) else MaterialTheme.colorScheme.surface
    val textPrimary = if (isOverlayDark) Color.White else MaterialTheme.colorScheme.onSurface
    val textSecondary = if (isOverlayDark) Color.White.copy(alpha = 0.68f) else MaterialTheme.colorScheme.onSurfaceVariant
    val dividerColor = if (isOverlayDark) Color.White.copy(alpha = 0.10f) else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)
    val tileInactiveBg = if (isOverlayDark) Color.White.copy(alpha = 0.08f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f)
    val tileActiveBg = if (isOverlayDark) MaterialTheme.colorScheme.primary.copy(alpha = 0.26f) else MaterialTheme.colorScheme.primaryContainer
    val tileActiveContent = if (isOverlayDark) Color.White else MaterialTheme.colorScheme.onPrimaryContainer
    val accent = MaterialTheme.colorScheme.primary

    val headerTitle = when (subPage) {
        SettingsSubPage.MAIN -> stringResource(R.string.player_settings)
        SettingsSubPage.QUALITY -> stringResource(R.string.live_menu_quality)
        SettingsSubPage.SOURCE -> stringResource(R.string.live_menu_source)
        SettingsSubPage.SPEED -> stringResource(R.string.mobile_speed)
        SettingsSubPage.AUDIO -> stringResource(R.string.mobile_audio)
        SettingsSubPage.SUBTITLES -> stringResource(R.string.player_subtitle_language)
        SettingsSubPage.LCROP -> stringResource(R.string.player_crop)
        SettingsSubPage.CHAPTERS -> stringResource(R.string.mobile_chapters)
    }

    Column(
        modifier = modifier
            .background(surfaceBg),
    ) {
        // Header bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (subPage != SettingsSubPage.MAIN) {
                IconButton(onClick = { subPage = SettingsSubPage.MAIN }, modifier = Modifier.size(40.dp)) {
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
                if (targetState != SettingsSubPage.MAIN) {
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
                    SettingsSubPage.MAIN -> {
                        val quickTiles = buildQuickTiles(config, onClose) { subPage = it }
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

                        // Quality
                        if (config.selectQuality != null && config.qualities.isNotEmpty()) {
                            SettingsNavRow(
                                icon = Icons.Default.HighQuality,
                                title = stringResource(R.string.live_menu_quality),
                                value = config.quality?.label.orEmpty(),
                                textPrimary = textPrimary,
                                textSecondary = textSecondary,
                                accent = accent,
                                onClick = { subPage = SettingsSubPage.QUALITY },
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
                                onClick = { subPage = SettingsSubPage.SOURCE },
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
                                onClick = { subPage = SettingsSubPage.SPEED },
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
                                onClick = { subPage = SettingsSubPage.AUDIO },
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

                        // Subtitle track / language selector
                        if (config.subtitleOptions.size > 1) {
                            SettingsNavRow(
                                icon = Icons.Default.Translate,
                                title = stringResource(R.string.player_subtitle_language),
                                value = config.currentSubtitleLabel.orEmpty(),
                                textPrimary = textPrimary,
                                textSecondary = textSecondary,
                                accent = accent,
                                onClick = { subPage = SettingsSubPage.SUBTITLES },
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
                                onClick = { subPage = SettingsSubPage.LCROP },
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

                        // Chapters (SMB / chaptered media)
                        if (config.chapters.isNotEmpty() && config.onSelectChapter != null) {
                            SettingsNavRow(
                                icon = Icons.Default.List,
                                title = stringResource(R.string.mobile_chapters),
                                value = config.chapters.size.toString(),
                                textPrimary = textPrimary,
                                textSecondary = textSecondary,
                                accent = textSecondary,
                                onClick = { subPage = SettingsSubPage.CHAPTERS },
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

                    SettingsSubPage.QUALITY -> {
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
                                    subPage = SettingsSubPage.MAIN
                                },
                            )
                        }
                    }

                    SettingsSubPage.SOURCE -> {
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
                                    subPage = SettingsSubPage.MAIN
                                },
                            )
                        }
                    }

                    SettingsSubPage.SPEED -> {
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

                    SettingsSubPage.AUDIO -> {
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
                                    subPage = SettingsSubPage.MAIN
                                },
                            )
                        }
                    }

                    SettingsSubPage.SUBTITLES -> {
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
                                    subPage = SettingsSubPage.MAIN
                                },
                            )
                        }
                    }

                    SettingsSubPage.LCROP -> {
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

                    SettingsSubPage.CHAPTERS -> {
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
private fun buildQuickTiles(
    config: MobilePlayerSettingsConfig,
    onClose: () -> Unit,
    onOpenSubPage: (SettingsSubPage) -> Unit,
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
                onOpenSubPage(SettingsSubPage.LCROP)
            },
        )
    }
    if (config.onCapture != null) {
        list += QuickTileItem(
            icon = Icons.Default.CameraAlt,
            label = stringResource(R.string.player_capture),
            active = false,
            onClick = {
                onClose()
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
    if (config.dataBroadcastingAvailable && config.onDataBroadcastingToggle != null) {
        list += QuickTileItem(
            icon = ImageVector.vectorResource(R.drawable.ic_data_broadcasting),
            label = stringResource(R.string.live_menu_data_broadcast),
            active = config.dataBroadcastingActive,
            onClick = {
                onClose()
                config.onDataBroadcastingToggle.invoke()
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
            .padding(horizontal = 12.dp, vertical = 10.dp),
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

private fun formatSpeed(speed: Float): String {
    val text = if (speed == speed.toInt().toFloat()) "${speed.toInt()}.0" else speed.toString()
    return "${text}×"
}
