@file:OptIn(
    androidx.tv.material3.ExperimentalTvMaterial3Api::class,
    androidx.compose.ui.ExperimentalComposeUiApi::class,
)

package com.beeregg2001.komorebi.ui.profile

import android.view.KeyEvent as AndroidKeyEvent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Backspace
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.beeregg2001.komorebi.R
import com.beeregg2001.komorebi.common.safeRequestFocusWithRetry
import com.beeregg2001.komorebi.data.profile.PROFILE_PIN_LENGTH
import com.beeregg2001.komorebi.data.profile.ProfilePinHasher
import com.beeregg2001.komorebi.data.profile.UserProfile
import com.beeregg2001.komorebi.ui.components.DialogActionButton
import com.beeregg2001.komorebi.ui.components.DialogActionRole
import com.beeregg2001.komorebi.ui.components.DialogBackdropScrim
import com.beeregg2001.komorebi.ui.components.ThemedDialogSurface
import com.beeregg2001.komorebi.ui.setting.handleSettingBackKey
import com.beeregg2001.komorebi.ui.theme.KomorebiTheme
import com.beeregg2001.komorebi.ui.theme.TvCardFocusBorderWidth
import com.beeregg2001.komorebi.ui.theme.tnum
import kotlinx.coroutines.delay
import java.io.File

enum class ProfilePinDialogMode {
    VERIFY,
    OWNER_ELEVATION,
    SET_NEW,
    CHANGE,
    REMOVE,
}

private enum class PinFlowStep {
    VERIFY_CURRENT,
    ENTER_NEW,
    CONFIRM_NEW,
}

@Composable
fun ProfilePinDialog(
    profile: UserProfile,
    mode: ProfilePinDialogMode,
    avatarFile: File? = null,
    cooldownRemainingSec: Int = 0,
    errorMessage: String? = null,
    onVerifyCurrentPin: (String) -> Boolean = { rawPin ->
        ProfilePinHasher.verify(rawPin, profile.pin)
    },
    onVerified: (String) -> Unit = {},
    onPinSet: (String) -> Unit = {},
    onPinRemoved: () -> Unit = {},
    onDismiss: () -> Unit,
) {
    val colors = KomorebiTheme.colors
    var step by remember(mode) {
        mutableStateOf(
            when (mode) {
                ProfilePinDialogMode.SET_NEW -> PinFlowStep.ENTER_NEW
                ProfilePinDialogMode.VERIFY,
                ProfilePinDialogMode.OWNER_ELEVATION,
                ProfilePinDialogMode.CHANGE,
                ProfilePinDialogMode.REMOVE,
                -> PinFlowStep.VERIFY_CURRENT
            },
        )
    }
    var enteredPin by remember(mode) { mutableStateOf("") }
    var pendingNewPin by remember(mode) { mutableStateOf("") }
    var localErrorText by remember(mode) { mutableStateOf<String?>(null) }
    var shakeTrigger by remember { mutableIntStateOf(0) }
    var isClosing by remember { mutableStateOf(false) }

    val incorrectErrorText = stringResource(R.string.profile_pin_error_incorrect)
    val mismatchErrorText = stringResource(R.string.profile_pin_error_mismatch)
    val cooldownErrorText = if (cooldownRemainingSec > 0) {
        stringResource(R.string.profile_pin_error_cooldown, cooldownRemainingSec)
    } else {
        null
    }

    val shakeOffsetDp = remember { Animatable(0f) }
    LaunchedEffect(shakeTrigger) {
        if (shakeTrigger > 0) {
            val keyframes = listOf(-12f, 12f, -9f, 9f, -5f, 5f, 0f)
            for (target in keyframes) {
                shakeOffsetDp.animateTo(target, animationSpec = tween(durationMillis = 40))
            }
        }
    }

    // 12 keypad cells: indices 0..8 -> "1".."9", 9 -> Clear, 10 -> "0", 11 -> Backspace
    val keypadRequesters = remember { List(12) { FocusRequester() } }
    val cancelRequester = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        withFrameNanos { }
        keypadRequesters[0].safeRequestFocusWithRetry("ProfilePinDialog_Initial")
    }

    fun triggerError(message: String) {
        enteredPin = ""
        localErrorText = message
        shakeTrigger++
    }

    fun submitCompletePin(pin: String) {
        if (cooldownRemainingSec > 0) {
            triggerError(cooldownErrorText ?: incorrectErrorText)
            return
        }
        when (step) {
            PinFlowStep.VERIFY_CURRENT -> {
                if (onVerifyCurrentPin(pin)) {
                    localErrorText = null
                    when (mode) {
                        ProfilePinDialogMode.VERIFY,
                        ProfilePinDialogMode.OWNER_ELEVATION,
                        -> {
                            isClosing = true
                            onVerified(pin)
                        }
                        ProfilePinDialogMode.CHANGE -> {
                            enteredPin = ""
                            pendingNewPin = ""
                            step = PinFlowStep.ENTER_NEW
                        }
                        ProfilePinDialogMode.REMOVE -> {
                            isClosing = true
                            onPinRemoved()
                        }
                        ProfilePinDialogMode.SET_NEW -> Unit
                    }
                } else {
                    triggerError(incorrectErrorText)
                }
            }

            PinFlowStep.ENTER_NEW -> {
                pendingNewPin = pin
                enteredPin = ""
                localErrorText = null
                step = PinFlowStep.CONFIRM_NEW
            }

            PinFlowStep.CONFIRM_NEW -> {
                if (pin == pendingNewPin) {
                    localErrorText = null
                    isClosing = true
                    onPinSet(pin)
                } else {
                    triggerError(mismatchErrorText)
                }
            }
        }
    }

    fun appendDigit(digit: Char) {
        if (cooldownRemainingSec > 0) {
            localErrorText = cooldownErrorText
            shakeTrigger++
            return
        }
        if (enteredPin.length >= PROFILE_PIN_LENGTH) return
        localErrorText = null
        val updated = enteredPin + digit
        enteredPin = updated
        if (updated.length == PROFILE_PIN_LENGTH) {
            submitCompletePin(updated)
        }
    }

    fun backspace() {
        if (enteredPin.isNotEmpty()) {
            enteredPin = enteredPin.dropLast(1)
            localErrorText = null
        }
    }

    fun clearDigits() {
        enteredPin = ""
        localErrorText = null
    }

    val titleText = when (mode) {
        ProfilePinDialogMode.VERIFY -> stringResource(R.string.profile_pin_enter_title)
        ProfilePinDialogMode.OWNER_ELEVATION -> stringResource(R.string.profile_pin_owner_title)
        ProfilePinDialogMode.SET_NEW -> when (step) {
            PinFlowStep.CONFIRM_NEW -> stringResource(R.string.profile_pin_confirm_title)
            else -> stringResource(R.string.profile_pin_set_title)
        }
        ProfilePinDialogMode.CHANGE -> stringResource(R.string.profile_pin_change_title)
        ProfilePinDialogMode.REMOVE -> stringResource(R.string.profile_pin_remove_title)
    }

    val subtitleText: String? = when (mode) {
        ProfilePinDialogMode.CHANGE -> when (step) {
            PinFlowStep.VERIFY_CURRENT -> stringResource(R.string.profile_pin_enter_title)
            PinFlowStep.ENTER_NEW -> stringResource(R.string.profile_pin_set_title)
            PinFlowStep.CONFIRM_NEW -> stringResource(R.string.profile_pin_confirm_title)
        }
        ProfilePinDialogMode.REMOVE -> stringResource(R.string.profile_pin_enter_title)
        else -> null
    }

    val displayedError = cooldownErrorText ?: errorMessage ?: localErrorText

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(DialogBackdropScrim)
            .focusProperties {
                onExit = { if (!isClosing) cancelFocusChange() }
            }
            .focusGroup()
            .handleSettingBackKey(usePreview = true) {
                isClosing = true
                onDismiss()
            }
            .onPreviewKeyEvent { event ->
                if (isClosing) return@onPreviewKeyEvent true
                val code = event.nativeKeyEvent.keyCode
                val isHandledPinKey =
                    code in AndroidKeyEvent.KEYCODE_0..AndroidKeyEvent.KEYCODE_9 ||
                        code in AndroidKeyEvent.KEYCODE_NUMPAD_0..AndroidKeyEvent.KEYCODE_NUMPAD_9 ||
                        code == AndroidKeyEvent.KEYCODE_DEL ||
                        code == AndroidKeyEvent.KEYCODE_CLEAR
                if (!isHandledPinKey) return@onPreviewKeyEvent false
                if (event.type == KeyEventType.KeyDown && event.nativeKeyEvent.repeatCount == 0) {
                    when {
                        code in AndroidKeyEvent.KEYCODE_0..AndroidKeyEvent.KEYCODE_9 -> {
                            appendDigit(('0'.code + (code - AndroidKeyEvent.KEYCODE_0)).toChar())
                        }
                        code in AndroidKeyEvent.KEYCODE_NUMPAD_0..AndroidKeyEvent.KEYCODE_NUMPAD_9 -> {
                            appendDigit(('0'.code + (code - AndroidKeyEvent.KEYCODE_NUMPAD_0)).toChar())
                        }
                        code == AndroidKeyEvent.KEYCODE_DEL -> backspace()
                        code == AndroidKeyEvent.KEYCODE_CLEAR -> clearDigits()
                    }
                }
                true
            },
        contentAlignment = Alignment.Center,
    ) {
        ThemedDialogSurface(width = 440.dp) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    ProfileAvatarView(
                        profile = profile,
                        size = 44.dp,
                        avatarFile = avatarFile,
                    )
                    Column {
                        Text(
                            text = profile.name,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (subtitleText != null) {
                            Text(
                                text = subtitleText,
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.textSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }

                Spacer(Modifier.height(14.dp))

                Text(
                    text = titleText,
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    color = colors.textPrimary,
                    textAlign = TextAlign.Center,
                )

                Spacer(Modifier.height(18.dp))

                // 4 PIN digit slots
                Row(
                    modifier = Modifier
                        .graphicsLayer {
                            translationX = shakeOffsetDp.value.dp.toPx()
                        },
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    repeat(PROFILE_PIN_LENGTH) { index ->
                        val isFilled = index < enteredPin.length
                        val slotBorderColor = when {
                            displayedError != null -> colors.danger
                            isFilled -> colors.accent
                            else -> colors.borderSubtle
                        }
                        Box(
                            modifier = Modifier
                                .size(width = 56.dp, height = 56.dp)
                                .background(colors.surface2, RoundedCornerShape(12.dp))
                                .border(1.5.dp, slotBorderColor, RoundedCornerShape(12.dp)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(14.dp)
                                    .background(
                                        color = if (isFilled) colors.textPrimary else Color.Transparent,
                                        shape = CircleShape,
                                    )
                                    .border(
                                        width = if (isFilled) 0.dp else 1.5.dp,
                                        color = if (isFilled) Color.Transparent else colors.textMuted,
                                        shape = CircleShape,
                                    ),
                            )
                        }
                    }
                }

                // Reserved fixed-height error slot so the dialog never jumps vertically
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(34.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    if (displayedError != null) {
                        Text(
                            text = displayedError,
                            style = MaterialTheme.typography.bodySmall.tnum,
                            color = colors.danger,
                            textAlign = TextAlign.Center,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                // 3x4 D-Pad Keypad
                Column(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    for (rowIndex in 0 until 4) {
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            for (colIndex in 0 until 3) {
                                val cellIndex = rowIndex * 3 + colIndex
                                val upRequester = if (rowIndex == 0) {
                                    FocusRequester.Cancel
                                } else {
                                    keypadRequesters[(rowIndex - 1) * 3 + colIndex]
                                }
                                val downRequester = if (rowIndex == 3) {
                                    cancelRequester
                                } else {
                                    keypadRequesters[(rowIndex + 1) * 3 + colIndex]
                                }
                                val leftRequester = if (colIndex == 0) {
                                    FocusRequester.Cancel
                                } else {
                                    keypadRequesters[cellIndex - 1]
                                }
                                val rightRequester = if (colIndex == 2) {
                                    FocusRequester.Cancel
                                } else {
                                    keypadRequesters[cellIndex + 1]
                                }

                                val cellModifier = Modifier
                                    .focusRequester(keypadRequesters[cellIndex])
                                    .focusProperties {
                                        up = upRequester
                                        down = downRequester
                                        left = leftRequester
                                        right = rightRequester
                                    }

                                when (cellIndex) {
                                    in 0..8 -> {
                                        val digitChar = ('1'.code + cellIndex).toChar()
                                        PinKeypadButton(
                                            label = digitChar.toString(),
                                            enabled = cooldownRemainingSec == 0,
                                            modifier = cellModifier,
                                            onClick = { appendDigit(digitChar) },
                                        )
                                    }
                                    9 -> {
                                        PinKeypadButton(
                                            label = stringResource(R.string.profile_pin_keypad_clear),
                                            isActionLabel = true,
                                            enabled = true,
                                            modifier = cellModifier,
                                            onClick = { clearDigits() },
                                        )
                                    }
                                    10 -> {
                                        PinKeypadButton(
                                            label = "0",
                                            enabled = cooldownRemainingSec == 0,
                                            modifier = cellModifier,
                                            onClick = { appendDigit('0') },
                                        )
                                    }
                                    11 -> {
                                        PinKeypadIconButton(
                                            contentDescription = stringResource(R.string.profile_pin_keypad_delete),
                                            modifier = cellModifier,
                                            onClick = { backspace() },
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                Spacer(Modifier.height(16.dp))

                DialogActionButton(
                    role = DialogActionRole.Secondary,
                    onClick = {
                        isClosing = true
                        onDismiss()
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(cancelRequester)
                        .focusProperties {
                            up = keypadRequesters[10]
                            down = FocusRequester.Cancel
                            left = FocusRequester.Cancel
                            right = FocusRequester.Cancel
                        },
                ) {
                    Text(stringResource(R.string.components_cancel))
                }
            }
        }
    }
}

@Composable
private fun PinKeypadButton(
    label: String,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    isActionLabel: Boolean = false,
) {
    val colors = KomorebiTheme.colors
    val shape = RoundedCornerShape(10.dp)
    Surface(
        onClick = { if (enabled) onClick() },
        enabled = enabled,
        modifier = modifier.size(width = 112.dp, height = 46.dp),
        shape = ClickableSurfaceDefaults.shape(shape),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.03f),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = colors.surface1,
            focusedContainerColor = colors.surface2,
            contentColor = if (isActionLabel) colors.textSecondary else colors.textPrimary,
            focusedContentColor = colors.textPrimary,
            disabledContainerColor = colors.surface1.copy(alpha = 0.4f),
            disabledContentColor = colors.textMuted,
        ),
        border = ClickableSurfaceDefaults.border(
            border = Border(BorderStroke(1.dp, colors.borderSubtle), shape = shape),
            focusedBorder = Border(BorderStroke(TvCardFocusBorderWidth, colors.accent), shape = shape),
        ),
    ) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(
                text = label,
                style = if (isActionLabel) {
                    MaterialTheme.typography.labelLarge
                } else {
                    MaterialTheme.typography.titleLarge.tnum
                },
                fontWeight = if (isActionLabel) FontWeight.Medium else FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun PinKeypadIconButton(
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = KomorebiTheme.colors
    val shape = RoundedCornerShape(10.dp)
    Surface(
        onClick = onClick,
        modifier = modifier.size(width = 112.dp, height = 46.dp),
        shape = ClickableSurfaceDefaults.shape(shape),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.03f),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = colors.surface1,
            focusedContainerColor = colors.surface2,
            contentColor = colors.textSecondary,
            focusedContentColor = colors.textPrimary,
        ),
        border = ClickableSurfaceDefaults.border(
            border = Border(BorderStroke(1.dp, colors.borderSubtle), shape = shape),
            focusedBorder = Border(BorderStroke(TvCardFocusBorderWidth, colors.accent), shape = shape),
        ),
    ) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.Backspace,
                contentDescription = contentDescription,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}
