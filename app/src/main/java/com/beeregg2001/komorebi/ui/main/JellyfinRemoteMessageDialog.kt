@file:OptIn(ExperimentalTvMaterial3Api::class, ExperimentalComposeUiApi::class)

package com.beeregg2001.komorebi.ui.main

import android.view.KeyEvent as AndroidKeyEvent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import moe.huggy.honorebi.ui.input.RemoteDialog
import androidx.compose.ui.window.DialogProperties
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.beeregg2001.komorebi.R
import com.beeregg2001.komorebi.common.safeRequestFocusWithRetry
import com.beeregg2001.komorebi.data.remote.JellyfinRemoteCommand
import com.beeregg2001.komorebi.ui.components.DialogActionButton
import com.beeregg2001.komorebi.ui.components.DialogActionRole
import com.beeregg2001.komorebi.ui.components.DialogBackdropScrim
import com.beeregg2001.komorebi.ui.components.ThemedDialogSurface
import com.beeregg2001.komorebi.ui.components.ignoreUnpairedConfirmKeyUp
import com.beeregg2001.komorebi.ui.theme.KomorebiTheme
import kotlinx.coroutines.launch

private const val JELLYFIN_REMOTE_MESSAGE_TAG = "JellyfinRemoteMessageDialog"
private const val JELLYFIN_REMOTE_MESSAGE_SCROLL_STEP_PX = 140

@Composable
internal fun JellyfinRemoteMessageDialog(
    messageId: Long,
    message: JellyfinRemoteCommand.Message,
    onDismiss: () -> Unit,
) {
    val colors = KomorebiTheme.colors
    val scope = rememberCoroutineScope()
    val scrollState = rememberScrollState()
    val confirmFocusRequester = remember { FocusRequester() }
    var isClosing by remember(messageId) { mutableStateOf(false) }
    var sawBackKeyDown by remember(messageId) { mutableStateOf(false) }

    val trimmedTitle = remember(message.title) { message.title.trim() }
    val trimmedText = remember(message.text) { message.text.trim() }
    val hasCustomTitle = trimmedTitle.isNotEmpty()
    val effectiveTitle = if (hasCustomTitle) {
        trimmedTitle
    } else {
        stringResource(R.string.jellyfin_remote_message_default_title)
    }

    val timeoutMs = message.timeoutMs?.takeIf { it > 0L }
    val remainingProgress = remember(messageId, timeoutMs) { Animatable(1f) }
    LaunchedEffect(messageId, timeoutMs) {
        scrollState.scrollTo(0)
        if (timeoutMs != null) {
            remainingProgress.snapTo(1f)
            remainingProgress.animateTo(
                targetValue = 0f,
                animationSpec = tween(
                    durationMillis = timeoutMs.coerceAtMost(Int.MAX_VALUE.toLong()).toInt(),
                    easing = LinearEasing,
                ),
            )
        }
    }

    LaunchedEffect(messageId) {
        withFrameNanos { }
        confirmFocusRequester.safeRequestFocusWithRetry(JELLYFIN_REMOTE_MESSAGE_TAG)
    }

    val dismissDialog: () -> Unit = {
        if (!isClosing) {
            isClosing = true
            onDismiss()
        }
    }

    val canScroll = scrollState.maxValue > 0

    RemoteDialog(
        onDismissRequest = dismissDialog,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
        ),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(DialogBackdropScrim)
                .focusProperties {
                    exit = { if (isClosing) FocusRequester.Default else FocusRequester.Cancel }
                }
                .focusGroup()
                .ignoreUnpairedConfirmKeyUp()
                .onFocusChanged {
                    if (!it.hasFocus) sawBackKeyDown = false
                }
                .onPreviewKeyEvent { event ->
                    val keyCode = event.nativeKeyEvent.keyCode
                    when (keyCode) {
                        AndroidKeyEvent.KEYCODE_BACK,
                        AndroidKeyEvent.KEYCODE_ESCAPE -> when (event.type) {
                            KeyEventType.KeyDown -> {
                                if (event.nativeKeyEvent.repeatCount == 0) {
                                    sawBackKeyDown = true
                                }
                                true
                            }
                            KeyEventType.KeyUp -> {
                                if (sawBackKeyDown) {
                                    sawBackKeyDown = false
                                    if (!event.nativeKeyEvent.isCanceled) dismissDialog()
                                }
                                true
                            }
                            else -> false
                        }
                        AndroidKeyEvent.KEYCODE_DPAD_DOWN -> {
                            if (event.type == KeyEventType.KeyDown && scrollState.maxValue > 0) {
                                scope.launch {
                                    val target = (scrollState.value + JELLYFIN_REMOTE_MESSAGE_SCROLL_STEP_PX)
                                        .coerceAtMost(scrollState.maxValue)
                                    scrollState.animateScrollTo(target)
                                }
                                true
                            } else {
                                false
                            }
                        }
                        AndroidKeyEvent.KEYCODE_DPAD_UP -> {
                            if (event.type == KeyEventType.KeyDown && scrollState.maxValue > 0) {
                                scope.launch {
                                    val target = (scrollState.value - JELLYFIN_REMOTE_MESSAGE_SCROLL_STEP_PX)
                                        .coerceAtLeast(0)
                                    scrollState.animateScrollTo(target)
                                }
                                true
                            } else {
                                false
                            }
                        }
                        else -> false
                    }
                },
            contentAlignment = Alignment.Center,
        ) {
            ThemedDialogSurface(
                width = 560.dp,
                contentPadding = PaddingValues(0.dp),
                modifier = Modifier.testTag("jellyfin_remote_message_dialog"),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 28.dp, vertical = 24.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        val badgeShape = RoundedCornerShape(11.dp)
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .background(colors.accentSoft, badgeShape)
                                .border(1.dp, colors.accent.copy(alpha = 0.24f), badgeShape),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = ImageVector.vectorResource(R.drawable.ic_jellyfin_logo),
                                contentDescription = null,
                                tint = colors.accent,
                                modifier = Modifier.size(20.dp),
                            )
                        }

                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            if (hasCustomTitle) {
                                Text(
                                    text = "Jellyfin",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = colors.accent,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.testTag("jellyfin_remote_message_eyebrow"),
                                )
                            }
                            Text(
                                text = effectiveTitle,
                                style = MaterialTheme.typography.headlineSmall,
                                color = colors.textPrimary,
                                fontWeight = FontWeight.Bold,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.testTag("jellyfin_remote_message_title"),
                            )
                        }
                    }

                    if (trimmedText.isNotEmpty()) {
                        Spacer(Modifier.height(18.dp))
                        val bodyShape = RoundedCornerShape(12.dp)
                        val trackColor = colors.borderSubtle
                        val thumbColor = colors.textMuted.copy(alpha = 0.72f)
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(colors.surface2, bodyShape)
                                .border(1.dp, colors.borderSubtle, bodyShape)
                                .drawWithContent {
                                    drawContent()
                                    val maxScroll = scrollState.maxValue
                                    val viewport = scrollState.viewportSize
                                    if (maxScroll > 0 && viewport > 0) {
                                        val padV = 12.dp.toPx()
                                        val trackWidth = 3.dp.toPx()
                                        val trackHeight = (size.height - padV * 2f).coerceAtLeast(0f)
                                        if (trackHeight > 0f) {
                                            val x = size.width - 8.dp.toPx() - trackWidth
                                            val radius = CornerRadius(trackWidth / 2f, trackWidth / 2f)
                                            drawRoundRect(
                                                color = trackColor,
                                                topLeft = Offset(x, padV),
                                                size = Size(trackWidth, trackHeight),
                                                cornerRadius = radius,
                                            )
                                            val thumbFraction = (viewport.toFloat() / (viewport + maxScroll).toFloat())
                                                .coerceIn(0.18f, 1f)
                                            val thumbHeight = (trackHeight * thumbFraction)
                                                .coerceAtLeast(24.dp.toPx())
                                                .coerceAtMost(trackHeight)
                                            val scrollProgress = (scrollState.value.toFloat() / maxScroll.toFloat())
                                                .coerceIn(0f, 1f)
                                            val thumbTop = padV + (trackHeight - thumbHeight) * scrollProgress
                                            drawRoundRect(
                                                color = thumbColor,
                                                topLeft = Offset(x, thumbTop),
                                                size = Size(trackWidth, thumbHeight),
                                                cornerRadius = radius,
                                            )
                                        }
                                    }
                                },
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 56.dp, max = 260.dp)
                                    .verticalScroll(scrollState)
                                    .padding(
                                        start = 18.dp,
                                        top = 16.dp,
                                        end = if (canScroll) 24.dp else 18.dp,
                                        bottom = 16.dp,
                                    ),
                            ) {
                                Text(
                                    text = trimmedText,
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = colors.textPrimary,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("jellyfin_remote_message_body"),
                                )
                            }
                        }
                    }

                    Spacer(Modifier.height(20.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (canScroll) {
                            Text(
                                text = stringResource(R.string.jellyfin_remote_message_scroll_hint),
                                style = MaterialTheme.typography.labelMedium,
                                color = colors.textMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(end = 16.dp)
                                    .testTag("jellyfin_remote_message_scroll_hint"),
                            )
                        } else {
                            Spacer(Modifier.weight(1f))
                        }

                        DialogActionButton(
                            role = DialogActionRole.Primary,
                            onClick = dismissDialog,
                            modifier = Modifier
                                .widthIn(min = 132.dp)
                                .focusRequester(confirmFocusRequester)
                                .testTag("jellyfin_remote_message_ok"),
                        ) {
                            Text(
                                text = stringResource(R.string.components_close),
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                }

                if (timeoutMs != null) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(3.dp)
                            .background(colors.borderSubtle)
                            .testTag("jellyfin_remote_message_timeout_bar"),
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(remainingProgress.value.coerceIn(0f, 1f))
                                .fillMaxHeight()
                                .background(colors.accent),
                        )
                    }
                }
            }
        }
    }
}
