package com.beeregg2001.komorebi.ui.video.components

import androidx.compose.ui.res.stringResource
import com.beeregg2001.komorebi.R

import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.*
import coil.compose.AsyncImage
import coil.request.CachePolicy
import coil.request.ImageRequest
import com.beeregg2001.komorebi.common.UrlBuilder
import com.beeregg2001.komorebi.common.LocalSpoilerBlurEnabled
import com.beeregg2001.komorebi.common.ProgramTimeFormatter
import com.beeregg2001.komorebi.common.maskSpoilerTitle
import com.beeregg2001.komorebi.data.model.RecordedProgram
import com.beeregg2001.komorebi.ui.components.DecoratedProgramText
import com.beeregg2001.komorebi.ui.components.isPlayableForBrowse
import com.beeregg2001.komorebi.ui.components.isRecordingInProgress
import com.beeregg2001.komorebi.ui.components.recordedThumbnailCacheKey
import com.beeregg2001.komorebi.ui.components.recordedThumbnailModel
import com.beeregg2001.komorebi.ui.components.tvConfirmOrMenuAction
import com.beeregg2001.komorebi.ui.theme.KomorebiTheme
import com.beeregg2001.komorebi.ui.theme.StatusAnalyzingColor
import com.beeregg2001.komorebi.ui.theme.StatusRecordingColor
import com.beeregg2001.komorebi.ui.theme.TvCardFamily
import com.beeregg2001.komorebi.ui.theme.TvCardRadiusListRow
import com.beeregg2001.komorebi.ui.theme.tvCardFocus
import com.beeregg2001.komorebi.ui.theme.tvCardMarquee
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

private val COLOR_GR = Color(0xFF1E88E5)
private val COLOR_BS = Color(0xFFE53935)
private val COLOR_CS = Color(0xFFFB8C00)
private val COLOR_DEFAULT = Color.Gray

@RequiresApi(Build.VERSION_CODES.O)
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun RecordListItem(
    program: RecordedProgram,
    backendType: String,
    konomiIp: String,
    konomiPort: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null,
    isPersistentFocused: Boolean = false,
    timeFormat: String = "24H"
) {
    val colors = KomorebiTheme.colors
    var isFocused by remember { mutableStateOf(false) }

    val isCurrentlyRecording = program.isRecordingInProgress()
    val isPlayable = program.isPlayableForBrowse()
    val isVisualFocused = isFocused || isPersistentFocused

    // フォーカス演出 (スケール / 枠) は共通トークンに一元化
    val focusSpec = tvCardFocus(TvCardFamily.LIST_ROW)

    // Repository側のURLを優先し、古い/検索直後のデータではIDから標準APIへフォールバックする。
    val fallbackUrl = program.apiThumbnailUrl ?: UrlBuilder.getThumbnailUrl(
        backendType,
        konomiIp,
        konomiPort,
        program.id.toString()
    )
    val primaryUrl = program.directThumbnailUrl ?: fallbackUrl

    // 現在表示を試みているURL（失敗したらfallbackUrlに切り替わる）
    var currentThumbnailUrl by remember(program.id, primaryUrl) { mutableStateOf(primaryUrl) }

    val (channelLabel, channelColor) = when (program.channel?.type) {
        "GR" -> "地デジ" to COLOR_GR
        "BS" -> "BS" to COLOR_BS
        "CS" -> "CS" to COLOR_CS
        else -> (program.channel?.type ?: "") to COLOR_DEFAULT
    }

    val currentPosition = program.playbackPosition.toLong()
    val inverseColor = if (colors.isDark) Color.Black else Color.White
    val context = LocalContext.current

    val imageRequest = remember(program.recordedThumbnailCacheKey(currentThumbnailUrl), currentThumbnailUrl) {
        val thumbnailCacheKey = program.recordedThumbnailCacheKey(currentThumbnailUrl)
        ImageRequest.Builder(context)
            .data(program.recordedThumbnailModel(currentThumbnailUrl))
            .placeholder(com.beeregg2001.komorebi.R.drawable.dark_image)
            .error(com.beeregg2001.komorebi.R.drawable.dark_image)
            .fallback(com.beeregg2001.komorebi.R.drawable.dark_image)
            .size(180, 100)
            .allowRgb565(true)
            .crossfade(false)
            .memoryCacheKey(thumbnailCacheKey)
            .diskCacheKey(thumbnailCacheKey)
            .memoryCachePolicy(CachePolicy.ENABLED)
            .diskCachePolicy(CachePolicy.ENABLED)
            .build()
    }

    val primaryTextColor = if (isVisualFocused) inverseColor else colors.textPrimary
    val secondaryTextColor =
        if (isVisualFocused) inverseColor.copy(alpha = 0.8f) else colors.textSecondary

    val displayDate = remember(program.startTime, timeFormat) {
        try {
            val zdt = ZonedDateTime.parse(program.startTime).withZoneSameInstant(java.time.ZoneId.systemDefault())
            ProgramTimeFormatter.formatDateTime(zdt, timeFormat, "yyyy/MM/dd(E)")
        } catch (e: Exception) {
            program.startTime.take(16).replace("-", "/")
        }
    }

    val durationDisplay = remember(program.recordedVideo.duration) {
        val totalSec = program.recordedVideo.duration.toLong()
        val h = totalSec / 3600
        val m = (totalSec % 3600) / 60
        val s = totalSec % 60
        if (h > 0) "(${h}:${m.toString().padStart(2, '0')}:${s.toString().padStart(2, '0')})"
        else "(${m}:${s.toString().padStart(2, '0')})"
    }

    val channelName = program.channel?.name ?: ""

    Surface(
        onClick = { if (isPlayable) onClick() },
        enabled = isPlayable,
        modifier = modifier
            .fillMaxWidth()
            .height(56.dp)
            .then(
                if (isPlayable && onLongClick != null) {
                    Modifier.tvConfirmOrMenuAction(onClick = onClick, onMenuAction = onLongClick)
                } else {
                    Modifier
                }
            )
            .onFocusChanged { isFocused = it.isFocused }
            .alpha(if (isPlayable) 1f else 0.5f),
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(TvCardRadiusListRow)),
        scale = ClickableSurfaceDefaults.scale(focusedScale = focusSpec.focusedScale),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = if (isVisualFocused) colors.textPrimary else Color.Transparent,
            focusedContainerColor = colors.textPrimary,
            contentColor = if (isVisualFocused) inverseColor else colors.textPrimary,
            focusedContentColor = inverseColor
        ),
        border = ClickableSurfaceDefaults.border(
            border = if (isPersistentFocused) focusSpec.focusedBorder else Border.None,
            focusedBorder = focusSpec.focusedBorder
        )
    ) {
        Row(modifier = Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .width(100.dp)
                    .fillMaxHeight()
                    .background(colors.surface)
            ) {
                AsyncImage(
                    model = imageRequest,
                    contentDescription = null,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop,
                    // DIRECT画像が無くてエラーになった場合、自動的にAPI(fallback)に切り替える
                    onError = {
                        if (currentThumbnailUrl == primaryUrl && primaryUrl != fallbackUrl) {
                            currentThumbnailUrl = fallbackUrl
                        }
                    }
                )
                if (channelLabel.isNotEmpty()) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(2.dp)
                            .background(channelColor.copy(alpha = 0.9f), RoundedCornerShape(2.dp))
                            .padding(horizontal = 4.dp, vertical = 1.dp)
                    ) {
                        Text(
                            text = channelLabel,
                            color = Color.White,
                            fontSize = 8.sp,
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center
                        )
                    }
                }
                if (currentPosition > 5) {
                    val totalDur = program.recordedVideo.duration
                    val progress =
                        if (totalDur > 0) (currentPosition.toFloat() / totalDur.toFloat()).coerceIn(
                            0f,
                            1f
                        ) else 0f
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(3.dp)
                            .background(Color.Black.copy(alpha = 0.5f))
                            .align(Alignment.BottomCenter)
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(progress)
                                .fillMaxHeight()
                                .background(colors.accent)
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(vertical = 1.dp, horizontal = 4.dp),
                verticalArrangement = Arrangement.Center
            ) {
                DecoratedProgramText(
                    text = maskSpoilerTitle(androidx.compose.ui.platform.LocalContext.current, 
                        program.title,
                        enabled = LocalSpoilerBlurEnabled.current,
                        isWatched = program.playbackPosition > 5.0,
                    ),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp,
                    color = primaryTextColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.tvCardMarquee(isVisualFocused)
                )
                Text(
                    text = "$displayDate $durationDisplay  $channelName",
                    style = MaterialTheme.typography.bodySmall,
                    color = secondaryTextColor,
                    fontSize = 13.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (isCurrentlyRecording) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    modifier = Modifier
                        .padding(start = 10.dp)
                        .background(
                            color = if (isVisualFocused) StatusRecordingColor else StatusRecordingColor.copy(alpha = 0.2f),
                            shape = RoundedCornerShape(6.dp),
                        )
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .background(
                                color = if (isVisualFocused) Color.White else StatusRecordingColor,
                                shape = androidx.compose.foundation.shape.CircleShape,
                            )
                    )
                    Text(
                        text = stringResource(R.string.video_ui_b46851bad96b),
                        color = if (isVisualFocused) Color.White else StatusRecordingColor,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                    )
                }
            } else if (!isPlayable) {
                Text(
                    text = stringResource(R.string.video_ui_d6b9b28de2c8),
                    color = if (isVisualFocused) Color.White else StatusAnalyzingColor,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    modifier = Modifier
                        .padding(start = 10.dp)
                        .background(
                            color = if (isVisualFocused) StatusAnalyzingColor else StatusAnalyzingColor.copy(alpha = 0.2f),
                            shape = RoundedCornerShape(6.dp),
                        )
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                )
            }
            Box(
                modifier = Modifier.width(32.dp),
                contentAlignment = Alignment.Center,
            ) {
                if (isFocused) {
                    Icon(
                        imageVector = Icons.Filled.KeyboardArrowRight,
                        contentDescription = "Menu",
                        tint = inverseColor.copy(alpha = 0.7f),
                        modifier = Modifier.size(24.dp),
                    )
                }
            }
        }
    }
}
