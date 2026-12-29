@file:OptIn(
    androidx.media3.common.util.UnstableApi::class,
    androidx.tv.material3.ExperimentalTvMaterial3Api::class
)

package com.beeregg2001.komorebi.ui.live
import androidx.compose.ui.res.stringResource
import com.beeregg2001.komorebi.R

import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.*
import com.beeregg2001.komorebi.ui.player.PlaybackLoadingNotice
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import coil.compose.AsyncImage
import com.beeregg2001.komorebi.data.model.Channel
import com.beeregg2001.komorebi.data.model.decorateLiveProgramTitle
import com.beeregg2001.komorebi.ui.components.PaidProgramBadge
import com.beeregg2001.komorebi.data.model.StreamSource
import com.beeregg2001.komorebi.ui.components.rememberChannelLogoImageLoader
import com.beeregg2001.komorebi.ui.components.rememberChannelLogoUrl
import com.beeregg2001.komorebi.ui.player.PLAYER_CONTROLS_AUTO_HIDE_MS
import com.beeregg2001.komorebi.ui.player.PlayerSurface
import com.beeregg2001.komorebi.ui.player.PlayerShellSubtitleLayer
import com.beeregg2001.komorebi.ui.player.PlayerSubtitleMode
import com.beeregg2001.komorebi.media.subtitle.NativeCaptionCue
import com.beeregg2001.komorebi.ui.theme.KomorebiTheme
import kotlinx.coroutines.delay

// ==============================================
// 本物のプレイヤーを配置した DualDisplayPlayer コンポーネント
// ==============================================
@RequiresApi(Build.VERSION_CODES.O)
@Composable
fun DualDisplayPlayer(
    state: LivePlayerState,
    leftChannel: Channel,
    getLogoUrl: suspend (String) -> String,
    shouldCropLogo: Boolean,
    isMiniListOpen: Boolean,
    isRetryFocusBlocked: Boolean,
    mainPlayer: ExoPlayer?,
    mainVideoWidth: Int,
    mainVideoHeight: Int,
    mainPixelRatio: Float,
    mainCaptionCue: NativeCaptionCue?,
    mainSuperimposeCue: NativeCaptionCue?,
    isMainBuffering: Boolean,
    dualPlayer: ExoPlayer?,
    dualVideoWidth: Int,
    dualVideoHeight: Int,
    dualPixelRatio: Float,
    dualCaptionCue: NativeCaptionCue?,
    dualSuperimposeCue: NativeCaptionCue?,
    isDualBuffering: Boolean,
    isSubtitleEnabled: Boolean,
    mainError: String?,
    onRetryMain: () -> Unit,
    onRetryDual: () -> Unit,
    mainFocusRequester: FocusRequester = remember { FocusRequester() },
    isFocusEnabled: Boolean = true,
) {
    val colors = KomorebiTheme.colors
    val animatedLeftWeight by animateFloatAsState(
        targetValue = state.leftScreenWeight,
        label = "leftWeight"
    )
    val animatedRightWeight by animateFloatAsState(
        targetValue = state.rightScreenWeight,
        label = "rightWeight"
    )

    var isIdle by remember { mutableStateOf(false) }

    LaunchedEffect(state.lastInteractionTime) {
        isIdle = false
        delay(PLAYER_CONTROLS_AUTO_HIDE_MS) // 5秒間操作がなければ idle 状態へ
        isIdle = true
    }

    val leftBorderColor by animateColorAsState(
        targetValue = if (state.activeDualPlayerIndex == 0) {
            if (isIdle && !isMiniListOpen) colors.accent.copy(alpha = 0.3f) else colors.accent
        } else {
            Color.Transparent
        },
        animationSpec = tween(500),
        label = "leftBorderColor"
    )

    val rightBorderColor by animateColorAsState(
        targetValue = if (state.activeDualPlayerIndex == 1) {
            if (isIdle && !isMiniListOpen) colors.accent.copy(alpha = 0.3f) else colors.accent
        } else {
            Color.Transparent
        },
        animationSpec = tween(500),
        label = "rightBorderColor"
    )

    val showInfo = !isIdle || isMiniListOpen

    Row(
        modifier = Modifier
            .fillMaxSize()
            .focusRequester(mainFocusRequester)
            .focusable(isFocusEnabled)
    ) {
        // --- 左画面 (メインプレイヤー) ---
        Box(
            modifier = Modifier
                .weight(animatedLeftWeight)
                .testTag("live-main-slot")
                .fillMaxHeight()
                .padding(2.dp)
                .background(Color.Black)
                .border(4.dp, leftBorderColor)
        ) {
            if (mainPlayer != null) {
                PlayerSurface(
                    player = mainPlayer,
                    resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT,
                    modifier = Modifier.fillMaxSize()
                )

            }
            LiveSlotStatus(
                error = mainError ?: state.sseDetail.takeIf { state.sseStatus == "Error" },
                loading = mainPlayer == null || isMainBuffering ||
                    (!leftChannel.supportsLiveStreamSession() &&
                        (state.sseStatus == "Standby" || state.sseStatus == "Offline")),
                message = state.sseDetail,
                onRetry = onRetryMain,
                focusRetry = state.activeDualPlayerIndex == 0 && !isRetryFocusBlocked,
                modifier = Modifier.align(Alignment.Center)
            )

            PlayerShellSubtitleLayer(
                mode = PlayerSubtitleMode.Arib(
                    caption = mainCaptionCue,
                    superimpose = mainSuperimposeCue,
                    captionVisible = isSubtitleEnabled,
                ),
            )

            androidx.compose.animation.AnimatedVisibility(
                visible = showInfo,
                enter = fadeIn(tween(500)),
                exit = fadeOut(tween(500)),
                modifier = Modifier.align(Alignment.BottomCenter)
            ) {
                DualChannelInfoOverlay(
                    channel = leftChannel,
                    isFocused = state.activeDualPlayerIndex == 0,
                    getLogoUrl = getLogoUrl,
                    shouldCropLogo = shouldCropLogo
                )
            }
        }

        // --- 右画面 (サブプレイヤー) ---
        Box(
            modifier = Modifier
                .weight(animatedRightWeight)
                .testTag("live-dual-slot")
                .fillMaxHeight()
                .padding(2.dp)
                .background(Color.Black)
                .border(4.dp, rightBorderColor)
        ) {
            if (state.dualRightChannel != null) {
                if (dualPlayer != null) {
                    PlayerSurface(
                        player = dualPlayer,
                        resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT,
                        modifier = Modifier.fillMaxSize()
                    )

                }
                LiveSlotStatus(
                    error = state.dualSseDetail.takeIf { state.dualSseStatus == "Error" },
                    loading = dualPlayer == null || isDualBuffering ||
                        (state.dualRightChannel?.supportsLiveStreamSession() != true &&
                            (state.dualSseStatus == "Standby" || state.dualSseStatus == "Offline")),
                    message = state.dualSseDetail,
                    onRetry = onRetryDual,
                    focusRetry = state.activeDualPlayerIndex == 1 && !isRetryFocusBlocked,
                    modifier = Modifier.align(Alignment.Center)
                )

                PlayerShellSubtitleLayer(
                    mode = PlayerSubtitleMode.Arib(
                        caption = dualCaptionCue,
                        superimpose = dualSuperimposeCue,
                        captionVisible = isSubtitleEnabled,
                    ),
                )

                androidx.compose.animation.AnimatedVisibility(
                    visible = showInfo,
                    enter = fadeIn(tween(500)),
                    exit = fadeOut(tween(500)),
                    modifier = Modifier.align(Alignment.BottomCenter)
                ) {
                    DualChannelInfoOverlay(
                        channel = state.dualRightChannel!!,
                        isFocused = state.activeDualPlayerIndex == 1,
                        getLogoUrl = getLogoUrl,
                        shouldCropLogo = shouldCropLogo
                    )
                }
            } else {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        if (isMiniListOpen) stringResource(R.string.appstrings_dual_right_selecting) else stringResource(R.string.appstrings_dual_right_unselected),
                        color = Color.White.copy(alpha = 0.5f),
                        style = MaterialTheme.typography.headlineSmall
                    )
                }
            }
        }
    }
}

@Composable
internal fun LiveSlotStatus(
    error: String?, loading: Boolean, message: String, onRetry: () -> Unit,
    focusRetry: Boolean = false,
    modifier: Modifier = Modifier
) {
    val retryFocus = remember { FocusRequester() }
    LaunchedEffect(error, focusRetry) {
        if (error != null && focusRetry) retryFocus.requestFocus()
    }
    if (error == null && loading) {
        PlaybackLoadingNotice(message.ifBlank { stringResource(R.string.appstrings_status_loading) }, modifier = modifier)
    }
    if (error != null) {
        Column(
            modifier = modifier.widthIn(max = 360.dp).padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Text(
                text = error,
                color = Color.White,
                style = MaterialTheme.typography.bodyLarge
            )
            if (error != null) {
                androidx.tv.material3.Button(onClick = onRetry, modifier = Modifier.focusRequester(retryFocus)) { Text(stringResource(R.string.appstrings_button_retry_tv)) }
            }
        }
    }
}

@Composable
fun DualDisplayMock(
    state: LivePlayerState,
    leftChannel: Channel,
    getLogoUrl: suspend (String) -> String,
    shouldCropLogo: Boolean,
    isMiniListOpen: Boolean
) {
    val colors = KomorebiTheme.colors
    val animatedLeftWeight by animateFloatAsState(
        targetValue = state.leftScreenWeight,
        label = "leftWeight"
    )
    val animatedRightWeight by animateFloatAsState(
        targetValue = state.rightScreenWeight,
        label = "rightWeight"
    )

    var isIdle by remember { mutableStateOf(false) }

    LaunchedEffect(state.lastInteractionTime) {
        isIdle = false
        delay(PLAYER_CONTROLS_AUTO_HIDE_MS)
        isIdle = true
    }

    val leftBorderColor by animateColorAsState(
        targetValue = if (state.activeDualPlayerIndex == 0) {
            if (isIdle && !isMiniListOpen) colors.accent.copy(alpha = 0.3f) else colors.accent
        } else {
            Color.Transparent
        },
        animationSpec = tween(500),
        label = "leftBorderColor"
    )

    val rightBorderColor by animateColorAsState(
        targetValue = if (state.activeDualPlayerIndex == 1) {
            if (isIdle && !isMiniListOpen) colors.accent.copy(alpha = 0.3f) else colors.accent
        } else {
            Color.Transparent
        },
        animationSpec = tween(500),
        label = "rightBorderColor"
    )

    val showInfo = !isIdle || isMiniListOpen

    Row(
        modifier = Modifier
            .fillMaxSize()
            .focusable()
    ) {
        Box(
            modifier = Modifier
                .weight(animatedLeftWeight)
                .fillMaxHeight()
                .padding(2.dp)
                .background(Color.Black)
                .border(4.dp, leftBorderColor)
        ) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    stringResource(R.string.appstrings_dual_mock_left),
                    color = Color.White.copy(alpha = 0.5f),
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    style = MaterialTheme.typography.headlineSmall
                )
            }

            androidx.compose.animation.AnimatedVisibility(
                visible = state.currentStreamSource == StreamSource.KONOMITV && (state.sseStatus == "Standby" || state.sseStatus == "Offline"),
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier.align(Alignment.Center)
            ) {
                PlaybackLoadingNotice(state.sseDetail)
            }

            androidx.compose.animation.AnimatedVisibility(
                visible = showInfo,
                enter = fadeIn(tween(500)),
                exit = fadeOut(tween(500)),
                modifier = Modifier.align(Alignment.BottomCenter)
            ) {
                DualChannelInfoOverlay(
                    channel = leftChannel,
                    isFocused = state.activeDualPlayerIndex == 0,
                    getLogoUrl = getLogoUrl,
                    shouldCropLogo = shouldCropLogo
                )
            }
        }

        Box(
            modifier = Modifier
                .weight(animatedRightWeight)
                .fillMaxHeight()
                .padding(2.dp)
                .background(Color.Black)
                .border(4.dp, rightBorderColor)
        ) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                val rightText = when {
                    state.activeDualPlayerIndex == 1 && isMiniListOpen -> stringResource(R.string.appstrings_dual_mock_right_selecting)
                    state.dualRightChannel != null -> stringResource(R.string.appstrings_dual_mock_right_selected)
                    else -> stringResource(R.string.appstrings_dual_mock_right_unselected)
                }
                Text(
                    rightText,
                    color = Color.White.copy(alpha = 0.5f),
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    style = MaterialTheme.typography.headlineSmall
                )
            }

            androidx.compose.animation.AnimatedVisibility(
                visible = state.currentStreamSource == StreamSource.KONOMITV && (state.dualSseStatus == "Standby" || state.dualSseStatus == "Offline"),
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier.align(Alignment.Center)
            ) {
                PlaybackLoadingNotice(state.dualSseDetail)
            }

            if (state.dualRightChannel != null) {
                androidx.compose.animation.AnimatedVisibility(
                    visible = showInfo,
                    enter = fadeIn(tween(500)),
                    exit = fadeOut(tween(500)),
                    modifier = Modifier.align(Alignment.BottomCenter)
                ) {
                    DualChannelInfoOverlay(
                        channel = state.dualRightChannel!!,
                        isFocused = state.activeDualPlayerIndex == 1,
                        getLogoUrl = getLogoUrl,
                        shouldCropLogo = shouldCropLogo
                    )
                }
            }
        }
    }
}

@Composable
fun DualChannelInfoOverlay(
    channel: Channel,
    isFocused: Boolean,
    getLogoUrl: suspend (String) -> String,
    shouldCropLogo: Boolean,
    modifier: Modifier = Modifier
) {
    val logoUrl = rememberChannelLogoUrl(channel.id, getLogoUrl)
    val playerContext = androidx.compose.ui.platform.LocalContext.current
    val imageLoader = rememberChannelLogoImageLoader()


    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(
                Brush.verticalGradient(
                    listOf(
                        Color.Transparent,
                        Color.Black.copy(alpha = 0.85f)
                    )
                )
            )
            .padding(start = 24.dp, end = 24.dp, top = 48.dp, bottom = 24.dp),
        verticalAlignment = Alignment.Bottom
    ) {
        coil.compose.AsyncImage(
            imageLoader = imageLoader,
            model = logoUrl,
            contentDescription = null,
            modifier = Modifier
                .width(56.dp)
                .height(31.5.dp),
            contentScale = if (shouldCropLogo) ContentScale.Crop else ContentScale.Fit
        )
        Spacer(modifier = Modifier.width(16.dp))
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.Bottom) {
                com.beeregg2001.komorebi.ui.player.liveChannelNumberLabel(playerContext, channel)?.let { label ->
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelMedium,
                        color = Color.White.copy(alpha = 0.8f),
                        modifier = Modifier.padding(bottom = 2.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                }
                androidx.tv.material3.Text(
                    text = channel.name,
                    style = androidx.tv.material3.MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (channel.hasPaidProgram) {
                    Spacer(modifier = Modifier.width(8.dp))
                    PaidProgramBadge(compact = true)
                }
            }
            Spacer(modifier = Modifier.height(4.dp))
            androidx.tv.material3.Text(
                text = channel.programPresent?.let {
                    decorateLiveProgramTitle(it.title, it, channel.hasPaidProgram)
                } ?: stringResource(R.string.appstrings_program_info_none),
                style = androidx.tv.material3.MaterialTheme.typography.bodyMedium,
                color = Color.White.copy(alpha = 0.9f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.then(if (isFocused) Modifier.basicMarquee(initialDelayMillis = 1500) else Modifier)
            )
        }
    }
}
