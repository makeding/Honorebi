@file:OptIn(ExperimentalTvMaterial3Api::class, ExperimentalComposeUiApi::class)

package com.beeregg2001.komorebi.ui.setting

import com.beeregg2001.komorebi.R
import androidx.compose.ui.res.stringResource
import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import moe.huggy.honorebi.ui.input.isBackOrEscape
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.tv.material3.*
import com.beeregg2001.komorebi.common.safeRequestFocus
import com.beeregg2001.komorebi.common.safeRequestFocusWithRetry
import com.beeregg2001.komorebi.ui.focus.awaitNextFrame
import com.beeregg2001.komorebi.ui.theme.tnum
import com.beeregg2001.komorebi.ui.theme.KomorebiTheme
import com.beeregg2001.komorebi.ui.theme.TvCardFocusBorderWidth
import com.beeregg2001.komorebi.ui.theme.TvCardRadiusListRow
import com.beeregg2001.komorebi.ui.components.DialogActionButton
import com.beeregg2001.komorebi.ui.components.DialogActionRole
import com.beeregg2001.komorebi.ui.components.DialogBackdropScrim
import com.beeregg2001.komorebi.ui.components.DialogQrCard
import com.beeregg2001.komorebi.ui.components.DialogUrlBox
import com.beeregg2001.komorebi.ui.components.ThemedDialogSurface
import com.beeregg2001.komorebi.ui.components.dialogForeground
import com.beeregg2001.komorebi.viewmodel.SettingsViewModel
import com.beeregg2001.komorebi.data.smb.SmbServer
import com.beeregg2001.komorebi.data.profile.DEFAULT_OWNER_PROFILE_ID
import com.beeregg2001.komorebi.data.profile.UserProfile
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import androidx.lifecycle.compose.collectAsStateWithLifecycle

internal fun Modifier.handleSettingBackKey(
    enabled: Boolean = true,
    usePreview: Boolean = false,
    onBack: () -> Unit,
): Modifier = composed {
    val currentEnabled by rememberUpdatedState(enabled)
    val currentOnBack by rememberUpdatedState(onBack)
    var sawBackKeyDown by remember { mutableStateOf(false) }

    BackHandler(enabled = currentEnabled) {
        currentOnBack()
    }

    val handler: (androidx.compose.ui.input.key.KeyEvent) -> Boolean = { event ->
        if (!isBackOrEscape(event.nativeKeyEvent.keyCode) || !currentEnabled) {
            false
        } else {
            when (event.type) {
                KeyEventType.KeyDown -> {
                    if (event.nativeKeyEvent.repeatCount == 0) {
                        sawBackKeyDown = true
                    }
                    true
                }
                KeyEventType.KeyUp -> {
                    if (sawBackKeyDown) {
                        sawBackKeyDown = false
                        if (!event.nativeKeyEvent.isCanceled) currentOnBack()
                    }
                    true
                }
                else -> false
            }
        }
    }

    this
        .onFocusChanged {
            if (!it.hasFocus) {
                sawBackKeyDown = false
            }
        }
        .let { base ->
            if (usePreview) base.onPreviewKeyEvent(handler) else base.onKeyEvent(handler)
        }
}

sealed class SettingDialogState {
    object None : SettingDialogState()
    data class Input(val title: String, val initialValue: String, val onConfirm: (String) -> Unit) :
        SettingDialogState()
    data class BatchInput(val onConfirm: (String, String) -> Unit) : SettingDialogState()
    data class Selection(
        val title: String,
        val options: List<Pair<String, String>>,
        val current: String,
        val onSelect: (String) -> Unit
    ) : SettingDialogState()

    data class MultiSelection(
        val title: String,
        val options: List<Pair<String, String>>,
        val currentSelections: Set<String>,
        val onConfirm: (Set<String>) -> Unit
    ) : SettingDialogState()

    data class ConfirmClear(
        val title: String,
        val message: String,
        val confirmButtonText: String? = null,
        val confirmRole: DialogActionRole = DialogActionRole.Destructive,
        val onConfirm: () -> Unit,
    ) : SettingDialogState()
    data class ClearWatchHistory(
        val isHonomiLoggedIn: Boolean,
        val onClearLocalOnly: () -> Unit,
        val onClearLocalAndCloud: () -> Unit,
    ) : SettingDialogState()

    object Licenses : SettingDialogState()
    data class LinkQr(val title: String, val url: String) : SettingDialogState()
    object GeminiSetup : SettingDialogState()
    data class ConnectionSetup(val source: String?) : SettingDialogState()
    object ScreensaverWebSetup : SettingDialogState()
    object DeviceCapabilities : SettingDialogState()
    object HonomiLogin : SettingDialogState()
    object HonoLink : SettingDialogState()
    object JellyfinHonoLink : SettingDialogState()
    object HonomiLogout : SettingDialogState()
    object DefaultHomeGuide : SettingDialogState()
    object NoSignalStylePreview : SettingDialogState()

    data class SmbAction(val target: SmbServer) : SettingDialogState()
    data class SmbSetup(val target: SmbServer? = null) : SettingDialogState()
    data class SmbManualInput(
        val target: SmbServer? = null,
        val canShareWithOthers: Boolean = true,
        val ownerProfileId: String = DEFAULT_OWNER_PROFILE_ID,
        val onConfirm: (SmbServer) -> Unit,
    ) : SettingDialogState()
    object JellyfinConnection : SettingDialogState()
    data class OwnerGuard(val onAuthorized: () -> Unit) : SettingDialogState()
    object AddProfile : SettingDialogState()
    data class EditProfile(val target: UserProfile) : SettingDialogState()
}

data class Category(val name: String, val icon: ImageVector)

fun getThemeFromModeAndSeason(isDark: Boolean, season: String): String {
    return when (season) {
        "DEFAULT" -> if (isDark) "MONOTONE" else "HIGHTONE"
        "SPRING" -> if (isDark) "SPRING" else "SPRING_LIGHT"
        "SUMMER" -> if (isDark) "SUMMER" else "SUMMER_LIGHT"
        "AUTUMN" -> if (isDark) "AUTUMN" else "AUTUMN_LIGHT"
        "WINTER" -> if (isDark) "WINTER_DARK" else "WINTER_LIGHT"
        "BLUE" -> if (isDark) "EPG_BLUE" else "EPG_BLUE_LIGHT"
        else -> if (isDark) "MONOTONE" else "HIGHTONE"
    }
}

@Composable
fun SettingsSection(title: String, content: @Composable ColumnScope.() -> Unit) {
    val colors = KomorebiTheme.colors
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            title,
            color = colors.textSecondary,
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.padding(start = 8.dp, bottom = 4.dp)
        )
        content()
    }
}

@Composable
fun CategoryItem(
    title: String,
    icon: ImageVector,
    isSelected: Boolean,
    onFocused: () -> Unit,
    onClick: () -> Unit,
    enabled: Boolean = true,
    modifier: Modifier = Modifier
) {
    val colors = KomorebiTheme.colors
    val interactionSource = remember { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()

    val itemShape = MaterialTheme.shapes.medium
    Surface(
        selected = isSelected,
        onClick = { if (enabled) onClick() },
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 3.dp, vertical = 3.dp)
            .focusProperties { canFocus = enabled }
            .onFocusChanged { if (it.isFocused && enabled) onFocused() },
        interactionSource = interactionSource,
        colors = SelectableSurfaceDefaults.colors(
            containerColor = Color.Transparent,
            selectedContainerColor = colors.accentSoft,
            focusedContainerColor = colors.surface2,
            contentColor = if (enabled) colors.textSecondary else colors.textSecondary.copy(alpha = 0.3f),
            selectedContentColor = colors.textPrimary,
            focusedContentColor = colors.textPrimary,
            focusedSelectedContainerColor = colors.surface2,
            focusedSelectedContentColor = colors.textPrimary,
        ),
        border = SelectableSurfaceDefaults.border(
            focusedBorder = Border(BorderStroke(2.dp, colors.accent), shape = itemShape),
            focusedSelectedBorder = Border(BorderStroke(2.dp, colors.accent), shape = itemShape),
        ),
        shape = SelectableSurfaceDefaults.shape(itemShape),
        scale = SelectableSurfaceDefaults.scale(
            focusedScale = 1.0f,
            focusedSelectedScale = 1.0f,
        )
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (isSelected) {
                Box(
                    Modifier
                        .width(3.dp)
                        .height(20.dp)
                        .background(colors.accent, MaterialTheme.shapes.small)
                )
                Spacer(Modifier.width(13.dp))
            } else {
                Spacer(Modifier.width(16.dp))
            }
            Icon(
                icon,
                contentDescription = null,
                modifier = Modifier.size(20.dp),
                tint = if (isSelected || isFocused) colors.accent else colors.textSecondary.copy(
                    alpha = if (enabled) 1f else 0.3f
                )
            )
            Spacer(Modifier.width(14.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = if (isSelected || isFocused) colors.textPrimary else colors.textSecondary.copy(
                    alpha = if (enabled) 1f else 0.3f
                )
            )
        }
    }
}

@Composable
fun SettingItem(
    title: String,
    value: String,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    modifier: Modifier = Modifier,
    focusedContainerColor: Color? = null,
    focusedContentColor: Color? = null,
    onClick: () -> Unit
) {
    val colors = KomorebiTheme.colors
    val interactionSource = remember { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()
    val customHighlight = focusedContainerColor != null
    val focusedBgColor = focusedContainerColor ?: colors.surface2
    val focusedTextColor = focusedContentColor ?: if (customHighlight) dialogForeground(focusedBgColor) else colors.textPrimary

    val itemShape = MaterialTheme.shapes.medium
    Surface(
        enabled = enabled,
        onClick = { if (enabled) onClick() },
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 3.dp, vertical = 3.dp)
            .focusProperties { canFocus = enabled },
        interactionSource = interactionSource,
        colors = ClickableSurfaceDefaults.colors(
            containerColor = colors.surface1,
            focusedContainerColor = focusedBgColor,
            contentColor = colors.textPrimary.copy(alpha = if (enabled) 1f else 0.4f),
            focusedContentColor = focusedTextColor
        ),
        border = ClickableSurfaceDefaults.border(
            border = Border(BorderStroke(1.dp, colors.borderSubtle), shape = itemShape),
            focusedBorder = if (customHighlight) Border.None else Border(BorderStroke(2.dp, colors.accent), shape = itemShape)
        ),
        shape = ClickableSurfaceDefaults.shape(itemShape),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.0f)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 24.dp, vertical = 18.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (icon != null) {
                Icon(
                    icon,
                    contentDescription = null,
                    modifier = Modifier.size(24.dp),
                    tint = if (isFocused && enabled) {
                        if (customHighlight) focusedTextColor else colors.accent
                    } else {
                        colors.textPrimary.copy(
                            alpha = if (enabled) 0.7f else 0.3f
                        )
                    }
                )
                Spacer(Modifier.width(16.dp))
            }
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.weight(1f),
                color = if (isFocused && enabled) focusedTextColor else Color.Unspecified
            )
            Text(
                text = value,
                textAlign = TextAlign.End,
                style = MaterialTheme.typography.bodyLarge.tnum,
                color = if (isFocused && enabled) {
                    if (customHighlight) focusedTextColor else colors.accent
                } else {
                    colors.textSecondary.copy(
                        alpha = if (enabled) 1f else 0.5f
                    )
                }
            )
        }
    }
}

// ★ 修正: 決定キーで入力モードにする（UX改善）と、システムへの自然な移動を実装
@Composable
fun DialogTextField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    isPassword: Boolean = false,
    focusRequester: FocusRequester = remember { FocusRequester() }
) {
    val colors = KomorebiTheme.colors
    val keyboardController = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current
    var isFocused by remember { mutableStateOf(false) }
    var isEditing by remember { mutableStateOf(false) } // ★ 追加: 決定キーで入力モードへ

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(52.dp)
            .background(
                colors.textPrimary.copy(if (isEditing) 0.15f else 0.05f),
                RoundedCornerShape(8.dp)
            )
            .border(
                BorderStroke(2.dp, if (isFocused) colors.accent else Color.Transparent),
                RoundedCornerShape(8.dp)
            ),
        contentAlignment = Alignment.CenterStart
    ) {
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            textStyle = TextStyle(color = colors.textPrimary, fontSize = 16.sp),
            cursorBrush = SolidColor(colors.textPrimary),
            visualTransformation = if (isPassword) PasswordVisualTransformation() else VisualTransformation.None,
            readOnly = !isEditing, // ★ 追加: 普段は読み取り専用にしてキーボードの自動表示を防ぐ
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .focusRequester(focusRequester)
                .onFocusChanged { itState ->
                    isFocused = itState.isFocused
                    if (!itState.isFocused) {
                        isEditing = false // フォーカスが外れたら編集モード解除
                    }
                }
                .onPreviewKeyEvent { event ->
                    if (event.type == KeyEventType.KeyDown) {
                        when (event.nativeKeyEvent.keyCode) {
                            android.view.KeyEvent.KEYCODE_DPAD_DOWN -> {
                                isEditing = false
                                keyboardController?.hide()
                                focusManager.moveFocus(FocusDirection.Down)
                                true
                            }

                            android.view.KeyEvent.KEYCODE_DPAD_UP -> {
                                isEditing = false
                                keyboardController?.hide()
                                focusManager.moveFocus(FocusDirection.Up)
                                true
                            }

                            android.view.KeyEvent.KEYCODE_DPAD_CENTER,
                            android.view.KeyEvent.KEYCODE_ENTER,
                            android.view.KeyEvent.KEYCODE_NUMPAD_ENTER -> {
                                isEditing = true
                                keyboardController?.show()
                                true
                            }

                            android.view.KeyEvent.KEYCODE_BACK,
                            android.view.KeyEvent.KEYCODE_ESCAPE -> {
                                if (isEditing) {
                                    isEditing = false
                                    keyboardController?.hide()
                                    true
                                } else {
                                    false
                                }
                            }

                            else -> false
                        }
                    } else false
                },
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = {
                isEditing = false
                keyboardController?.hide()
                focusManager.moveFocus(FocusDirection.Down)
            }),
            decorationBox = { innerTextField ->
                Box(contentAlignment = Alignment.CenterStart) {
                    if (value.isEmpty()) Text(
                        text = placeholder,
                        color = colors.textSecondary.copy(0.5f),
                        fontSize = 16.sp
                    )
                    innerTextField()
                }
            }
        )
    }
}

@Composable
fun InputDialog(
    title: String,
    initialValue: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    val colors = KomorebiTheme.colors
    var value by remember { mutableStateOf(initialValue) }
    val focusRequester = remember { FocusRequester() }
    var isClosing by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) { delay(150); focusRequester.safeRequestFocus() }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(DialogBackdropScrim)
            .focusProperties {
                exit = { if (isClosing) FocusRequester.Default else FocusRequester.Cancel }
            }
            .focusGroup()
            .handleSettingBackKey { isClosing = true; onDismiss() },
        contentAlignment = Alignment.Center
    ) {
        ThemedDialogSurface(width = 540.dp) {
            Column(
                verticalArrangement = Arrangement.spacedBy(20.dp)
            ) {
                Text(
                    title,
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold
                )
                DialogTextField(
                    value = value,
                    onValueChange = { value = it },
                    placeholder = "",
                    focusRequester = focusRequester
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    DialogActionButton(DialogActionRole.Secondary, { isClosing = true; onDismiss() }, Modifier.weight(1f)) { Text(stringResource(R.string.setting_text_269b0f92e460)) }
                    DialogActionButton(DialogActionRole.Primary, { isClosing = true; onConfirm(value) }, Modifier.weight(1f)) { Text("OK") }
                }
            }
        }
    }
}

@Composable
fun HonomiLoginDialog(
    isLoading: Boolean,
    error: String?,
    onDismiss: () -> Unit,
    onStart: () -> Unit,
    pairing: com.beeregg2001.komorebi.data.model.DeviceAuthRequest?,
    verificationUrl: String?,
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val colors = KomorebiTheme.colors
    val qrBitmap = verificationUrl?.let { rememberQrBitmap(it, 360, margin = 2) }
    var remaining by remember(pairing) { mutableIntStateOf(pairing?.expiresIn ?: 0) }
    LaunchedEffect(pairing, error) {
        if (pairing == null || error != null) return@LaunchedEffect
        val deadline = android.os.SystemClock.elapsedRealtime() + pairing.expiresIn * 1000L
        while (remaining > 0) {
            delay(1000)
            remaining = ((deadline - android.os.SystemClock.elapsedRealtime() + 999) / 1000).toInt().coerceAtLeast(0)
        }
    }
    val cancelRequester = remember { FocusRequester() }
    var isClosing by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { onStart() }
    LaunchedEffect(isLoading) {
        if (!isLoading) {
            delay(120)
            cancelRequester.safeRequestFocusWithRetry("HonomiLogin_Cancel")
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(DialogBackdropScrim)
            .focusProperties {
                onExit = { if (!isClosing) cancelFocusChange() }
            }
            .focusGroup()
            .handleSettingBackKey(enabled = !isLoading) {
                isClosing = true
                onDismiss()
            },
        contentAlignment = Alignment.Center,
    ) {
        ThemedDialogSurface(width = 680.dp) {
            Column(verticalArrangement = Arrangement.spacedBy(20.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.setting_text_927fa2b923b8), Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                    if (pairing != null && error == null) {
                        Text(stringResource(R.string.honomi_pair_remaining, remaining / 60, remaining % 60),
                            style = MaterialTheme.typography.labelLarge.tnum, color = colors.textSecondary)
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth().heightIn(min = 212.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(28.dp),
                ) {
                    if (error == null) {
                        DialogQrCard(
                            bitmap = qrBitmap,
                            contentDescription = context.getString(R.string.setting_text_65ca85866812),
                            size = 212.dp,
                        )
                    }
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        if (error != null) {
                            Text(error, color = colors.danger, style = MaterialTheme.typography.bodyMedium)
                        } else if (pairing != null) {
                            Text(stringResource(R.string.honomi_pair_scan), style = MaterialTheme.typography.titleMedium)
                            Text(stringResource(R.string.honomi_pair_confirm), style = MaterialTheme.typography.bodyMedium, color = colors.textSecondary)
                            Text(
                                text = pairing.userCode.chunked(4).joinToString(" "),
                                style = MaterialTheme.typography.displaySmall.tnum,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 4.sp,
                                color = colors.accent,
                            )
                            DialogUrlBox(url = pairing.verificationUrl.substringBefore('?'), label = stringResource(R.string.honomi_pair_manual))
                        }
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    DialogActionButton(
                        DialogActionRole.Secondary,
                        { isClosing = true; onDismiss() },
                        Modifier.weight(1f).focusRequester(cancelRequester),
                        enabled = !isLoading,
                    ) { Text(stringResource(R.string.setting_text_269b0f92e460)) }
                    if (error != null) {
                        DialogActionButton(DialogActionRole.Primary, onStart, Modifier.weight(1f), enabled = !isLoading) {
                            Text(stringResource(R.string.setting_text_5213848aa02c))
                        }
                    }
                    if (isLoading) CircularProgressIndicator(Modifier.size(36.dp).align(Alignment.CenterVertically))
                }
            }
        }
    }
}

@Composable
fun LinkQrDialog(
    title: String,
    url: String,
    onDismiss: () -> Unit,
) {
    val colors = KomorebiTheme.colors
    val qrBitmap = rememberQrBitmap(url, 300, margin = 1)
    val closeRequester = remember { FocusRequester() }

    LaunchedEffect(url) {
        delay(120)
        closeRequester.safeRequestFocusWithRetry("LinkQrDialog_close")
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(DialogBackdropScrim)
            .focusProperties { exit = { FocusRequester.Cancel } }
            .focusGroup()
            .handleSettingBackKey { onDismiss() },
        contentAlignment = Alignment.Center,
    ) {
        ThemedDialogSurface(width = 520.dp) {
            Column(
                verticalArrangement = Arrangement.spacedBy(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    title,
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    stringResource(R.string.appstrings_dialog_link_hint),
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.textSecondary,
                    textAlign = TextAlign.Center
                )
                DialogQrCard(
                    bitmap = qrBitmap,
                    contentDescription = title,
                    size = 220.dp,
                )
                DialogUrlBox(url = url)
                DialogActionButton(
                    DialogActionRole.Secondary,
                    onDismiss,
                    Modifier.fillMaxWidth().focusRequester(closeRequester),
                ) { Text(stringResource(R.string.setting_text_3da5c1855151)) }
            }
        }
    }
}

@Composable
fun DefaultHomeGuideDialog(
    environment: HomeEnvironment,
    isDefaultHome: Boolean,
    onOpenHomeSettings: () -> Unit,
    onDismiss: () -> Unit,
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val colors = KomorebiTheme.colors
    val qrBitmap = rememberQrBitmap(LauncherEnvironmentDetector.TV_TWEAKS_URL, 170)
    val primaryRequester = remember { FocusRequester() }
    val closeRequester = remember { FocusRequester() }

    // ダイアログ表示直後はノードが未 attach のことがあるため、リトライ付きで
    // 確実にダイアログ内へフォーカスを移す。失敗すると背面の設定リストに
    // フォーカスが残り、操作を奪われたように見える。
    LaunchedEffect(environment) {
        delay(120)
        if (environment == HomeEnvironment.ANDROID_TV) {
            primaryRequester.safeRequestFocusWithRetry("DefaultHomeGuide_primary")
        } else {
            closeRequester.safeRequestFocusWithRetry("DefaultHomeGuide_close")
        }
    }

    val environmentLabel = when (environment) {
        HomeEnvironment.ANDROID_TV -> "Android TV"
        HomeEnvironment.GOOGLE_TV -> "Google TV"
        HomeEnvironment.UNKNOWN -> context.getString(R.string.setting_text_ce01c698b9f7)
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(DialogBackdropScrim)
            // ダイアログ外（背面の設定画面）へフォーカスが逃げないようにする。
            .focusProperties { exit = { FocusRequester.Cancel } }
            .focusGroup()
            .handleSettingBackKey { onDismiss() },
        contentAlignment = Alignment.Center,
    ) {
        // 1080p の Android TV は概ね 540dp 高。横並びレイアウトで画面内に収める。
        val dialogMaxHeight = maxHeight * 0.9f
        val dialogWidth = if (environment == HomeEnvironment.GOOGLE_TV) 640.dp else 560.dp

        ThemedDialogSurface(
            width = dialogWidth,
            modifier = Modifier.heightIn(max = dialogMaxHeight),
        ) {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(vertical = 2.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        stringResource(R.string.appstrings_dialog_default_home_title),
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        "$environmentLabel ・ " + stringResource(if (isDefaultHome) R.string.appstrings_settings_value_default_home_on
                        else R.string.appstrings_settings_value_default_home_off),
                        style = MaterialTheme.typography.labelLarge,
                        color = if (isDefaultHome) colors.accent else colors.textSecondary,
                        fontWeight = FontWeight.Bold,
                    )
                }

                when (environment) {
                    HomeEnvironment.ANDROID_TV -> {
                        Text(
                            context.getString(R.string.setting_text_56af0059ae49),
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.textSecondary,
                        )
                        DialogActionButton(
                            DialogActionRole.Primary,
                            onOpenHomeSettings,
                            Modifier.fillMaxWidth().focusRequester(primaryRequester),
                        ) { Text(stringResource(R.string.setting_text_7a96ceecbedc)) }
                    }

                    HomeEnvironment.GOOGLE_TV -> {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(24.dp),
                        ) {
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Text(
                                    context.getString(R.string.setting_text_a0f3c2f402b1),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = colors.textSecondary,
                                )
                                DialogUrlBox(
                                    url = LauncherEnvironmentDetector.TV_TWEAKS_URL,
                                    label = context.getString(R.string.setting_text_3636d11bb6df),
                                )
                            }
                            DialogQrCard(
                                bitmap = qrBitmap,
                                contentDescription = context.getString(R.string.setting_text_7e61a75717f8),
                                size = 160.dp,
                            )
                        }
                    }

                    HomeEnvironment.UNKNOWN -> {
                        Text(
                            context.getString(R.string.setting_text_573cf2666510),
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.textSecondary,
                        )
                    }
                }

                var tvTweaksInstallStatus by remember { mutableStateOf<String?>(null) }
                var isInstallingTvTweaks by remember { mutableStateOf(false) }
                var availableTvTweaksUpdate by remember { mutableStateOf<String?>(null) }
                val tvTweaksScope = rememberCoroutineScope()
                val tvTweaksContext = androidx.compose.ui.platform.LocalContext.current
                val installedTvTweaksVersionCode = remember(tvTweaksContext) {
                    runCatching {
                        val info = tvTweaksContext.packageManager.getPackageInfo("moe.huggy.tvtweaks", 0)
                        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) {
                            info.longVersionCode
                        } else {
                            @Suppress("DEPRECATION")
                            info.versionCode.toLong()
                        }
                    }.getOrNull()
                }
                LaunchedEffect(environment, installedTvTweaksVersionCode) {
                    if (environment != HomeEnvironment.GOOGLE_TV || installedTvTweaksVersionCode == null) return@LaunchedEffect
                    val remoteName = try {
                        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                            val jsonText = java.net.URL("https://huggy.moe/downloads/tvtweaks/latest.json").readText()
                            val json = org.json.JSONObject(jsonText)
                            val remoteCode = json.optLong("versionCode", 0L)
                            val name = json.optString("versionName", "")
                            if (remoteCode > installedTvTweaksVersionCode && name.isNotBlank()) name else null
                        }
                    } catch (e: kotlinx.coroutines.CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        null
                    }
                    if (remoteName != null) {
                        availableTvTweaksUpdate = remoteName
                        if (tvTweaksInstallStatus == null) {
                            tvTweaksInstallStatus = context.getString(R.string.setting_text_dda15bfd9fe8 , remoteName)
                        }
                    }
                }

                val activeTvTweaksReceiver = remember { mutableStateOf<android.content.BroadcastReceiver?>(null) }
                val isTvTweaksDisposed = remember(tvTweaksContext) { java.util.concurrent.atomic.AtomicBoolean(false) }
                DisposableEffect(tvTweaksContext) {
                    isTvTweaksDisposed.set(false)
                    val appContext = tvTweaksContext.applicationContext
                    onDispose {
                        isTvTweaksDisposed.set(true)
                        activeTvTweaksReceiver.value?.let { receiver ->
                            runCatching { appContext.unregisterReceiver(receiver) }
                        }
                        activeTvTweaksReceiver.value = null
                    }
                }

                if (tvTweaksInstallStatus != null) {
                    Text(
                        tvTweaksInstallStatus!!,
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textSecondary,
                    )
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp, bottom = 2.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.End),
                ) {
                    if (environment == HomeEnvironment.GOOGLE_TV) {
                        if (installedTvTweaksVersionCode != null) {
                            DialogActionButton(
                                DialogActionRole.Primary,
                                onClick = {
                                    val launchIntent = tvTweaksContext.packageManager
                                        .getLeanbackLaunchIntentForPackage("moe.huggy.tvtweaks")
                                        ?: tvTweaksContext.packageManager
                                            .getLaunchIntentForPackage("moe.huggy.tvtweaks")
                                    if (launchIntent != null) {
                                        launchIntent.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                                        runCatching { tvTweaksContext.startActivity(launchIntent) }
                                    } else {
                                        tvTweaksInstallStatus = context.getString(R.string.setting_text_5534e0d2f28f)
                                    }
                                },
                            ) { Text(stringResource(R.string.setting_text_327c56ffeb9e)) }
                        }
                        DialogActionButton(
                            if (installedTvTweaksVersionCode != null) DialogActionRole.Secondary else DialogActionRole.Primary,
                            onClick = {
                                if (isInstallingTvTweaks) return@DialogActionButton
                                isInstallingTvTweaks = true
                                tvTweaksInstallStatus = context.getString(R.string.setting_text_7fd1b7741840)
                                tvTweaksScope.launch(kotlinx.coroutines.Dispatchers.IO) {
                                    val appContext = tvTweaksContext.applicationContext
                                    try {
                                        val apkUrl = runCatching {
                                            val jsonText = java.net.URL("https://huggy.moe/downloads/tvtweaks/latest.json").readText()
                                            org.json.JSONObject(jsonText).optString("apkUrl")
                                                .ifBlank { "https://huggy.moe/downloads/tvtweaks/tvtweaks-release-0.1.0.apk" }
                                        }.getOrDefault("https://huggy.moe/downloads/tvtweaks/tvtweaks-release-0.1.0.apk")

                                        if (isTvTweaksDisposed.get()) return@launch
                                        ensureActive()

                                        val installer = appContext.packageManager.packageInstaller
                                        val params = android.content.pm.PackageInstaller.SessionParams(
                                            android.content.pm.PackageInstaller.SessionParams.MODE_FULL_INSTALL,
                                        )
                                        val sessionId = installer.createSession(params)
                                        var committed = false
                                        installer.openSession(sessionId).use { session ->
                                            try {
                                                java.net.URL(apkUrl).openStream().use { input ->
                                                    session.openWrite("tvtweaks.apk", 0, -1).use { out ->
                                                        input.copyTo(out)
                                                        session.fsync(out)
                                                    }
                                                }
                                                ensureActive()
                                                if (isTvTweaksDisposed.get()) return@launch
                                                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                                                    ensureActive()
                                                    if (isTvTweaksDisposed.get()) return@withContext
                                                    val action = "com.beeregg2001.komorebi.TVTWEAKS_INSTALL"
                                                    val receiver = object : android.content.BroadcastReceiver() {
                                                        override fun onReceive(ctx: android.content.Context?, intent: android.content.Intent?) {
                                                            if (intent?.action != action) return
                                                            val status = intent.getIntExtra(
                                                                android.content.pm.PackageInstaller.EXTRA_STATUS,
                                                                android.content.pm.PackageInstaller.STATUS_FAILURE,
                                                            )
                                                            if (status == android.content.pm.PackageInstaller.STATUS_PENDING_USER_ACTION) {
                                                                @Suppress("DEPRECATION")
                                                                val confirm = intent.getParcelableExtra<android.content.Intent>(android.content.Intent.EXTRA_INTENT)
                                                                if (confirm != null && !isTvTweaksDisposed.get()) {
                                                                    confirm.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                                                                    runCatching { appContext.startActivity(confirm) }
                                                                }
                                                            } else {
                                                                runCatching { appContext.unregisterReceiver(this) }
                                                                if (!isTvTweaksDisposed.get()) {
                                                                    if (activeTvTweaksReceiver.value === this) {
                                                                        activeTvTweaksReceiver.value = null
                                                                    }
                                                                    isInstallingTvTweaks = false
                                                                    tvTweaksInstallStatus = if (status == android.content.pm.PackageInstaller.STATUS_SUCCESS) {
                                                                        context.getString(R.string.setting_text_c67393221027)
                                                                    } else {
                                                                        context.getString(R.string.setting_text_2f86cad59601 , status)
                                                                    }
                                                                }
                                                            }
                                                        }
                                                    }
                                                    activeTvTweaksReceiver.value?.let { previous ->
                                                        runCatching { appContext.unregisterReceiver(previous) }
                                                    }
                                                    androidx.core.content.ContextCompat.registerReceiver(
                                                        appContext,
                                                        receiver,
                                                        android.content.IntentFilter(action),
                                                        androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED,
                                                    )
                                                    activeTvTweaksReceiver.value = receiver
                                                    try {
                                                        val pi = android.app.PendingIntent.getBroadcast(
                                                            appContext,
                                                            sessionId,
                                                            android.content.Intent(action).setPackage(appContext.packageName),
                                                            android.app.PendingIntent.FLAG_UPDATE_CURRENT or android.app.PendingIntent.FLAG_MUTABLE,
                                                        )
                                                        session.commit(pi.intentSender)
                                                        committed = true
                                                    } catch (e: Exception) {
                                                        runCatching { appContext.unregisterReceiver(receiver) }
                                                        if (activeTvTweaksReceiver.value === receiver) {
                                                            activeTvTweaksReceiver.value = null
                                                        }
                                                        throw e
                                                    }
                                                }
                                            } finally {
                                                if (!committed) {
                                                    runCatching { session.abandon() }
                                                }
                                            }
                                        }
                                    } catch (e: kotlinx.coroutines.CancellationException) {
                                        throw e
                                    } catch (e: Exception) {
                                        if (!isTvTweaksDisposed.get()) {
                                            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                                                if (!isTvTweaksDisposed.get()) {
                                                    isInstallingTvTweaks = false
                                                    tvTweaksInstallStatus = context.getString(R.string.setting_text_1f27fa5937b3 , e.message)
                                                }
                                            }
                                        }
                                    }
                                }
                            },
                        ) {
                            Text(
                                when {
                                    isInstallingTvTweaks -> context.getString(R.string.setting_text_7d1ba13e8fdc)
                                    availableTvTweaksUpdate != null -> context.getString(R.string.setting_text_97ecfa02e79d , availableTvTweaksUpdate)
                                    installedTvTweaksVersionCode != null -> context.getString(R.string.setting_text_dca5a25e42bc)
                                    else -> context.getString(R.string.setting_text_9a9f979410ed)
                                },
                            )
                        }
                    }
                    DialogActionButton(
                        DialogActionRole.Secondary,
                        onDismiss,
                        Modifier.focusRequester(closeRequester),
                    ) { Text(stringResource(R.string.setting_text_3da5c1855151)) }
                }
            }
        }
    }
}

@Composable
fun BatchInputDialog(onDismiss: () -> Unit, onConfirm: (String, String) -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val colors = KomorebiTheme.colors
    var name by remember { mutableStateOf("") }
    var path by remember { mutableStateOf("") }
    val focusRequester = remember { FocusRequester() }
    var isClosing by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) { delay(150); focusRequester.safeRequestFocus() }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(DialogBackdropScrim)
            .focusProperties {
                exit = { if (isClosing) FocusRequester.Default else FocusRequester.Cancel }
            }
            .focusGroup()
            .handleSettingBackKey { isClosing = true; onDismiss() },
        contentAlignment = Alignment.Center
    ) {
        ThemedDialogSurface(width = 540.dp) {
            Column(
                verticalArrangement = Arrangement.spacedBy(20.dp)
            ) {
                Text(
                    context.getString(R.string.setting_text_53a2c24b604d),
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold
                )
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        context.getString(R.string.setting_text_6ac1f4aae5bc),
                        style = MaterialTheme.typography.labelMedium,
                        color = colors.textSecondary
                    )
                    DialogTextField(
                        value = name,
                        onValueChange = { name = it },
                        placeholder = context.getString(R.string.setting_text_8ff08747a052),
                        focusRequester = focusRequester
                    )
                }
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        context.getString(R.string.setting_text_ae0b7c2c374c),
                        style = MaterialTheme.typography.labelMedium,
                        color = colors.textSecondary
                    )
                    DialogTextField(
                        value = path,
                        onValueChange = { path = it },
                        placeholder = "/var/local/edcb/transcode.sh"
                    )
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    DialogActionButton(DialogActionRole.Secondary, { isClosing = true; onDismiss() }, Modifier.weight(1f)) { Text(stringResource(R.string.setting_text_269b0f92e460)) }
                    DialogActionButton(DialogActionRole.Primary, onClick = {
                            if (name.isNotBlank() && path.isNotBlank()) {
                                isClosing = true
                                onConfirm(name, path)
                            }
                        }, modifier = Modifier.weight(1f),
                        enabled = name.isNotBlank() && path.isNotBlank()
                    ) { Text(stringResource(R.string.setting_text_aec344de806d)) }
                }
            }
        }
    }
}

@Composable
fun SmbManualInputDialog(
    target: SmbServer?,
    onDismiss: () -> Unit,
    onConfirm: (SmbServer) -> Unit,
    canShareWithOthers: Boolean = true,
    ownerProfileId: String = DEFAULT_OWNER_PROFILE_ID,
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val colors = KomorebiTheme.colors
    var name by remember { mutableStateOf(target?.name ?: "") }
    var ip by remember { mutableStateOf(target?.ip ?: "") }
    var port by remember { mutableStateOf(target?.port ?: "445") }
    var user by remember { mutableStateOf(target?.user ?: "") }
    var password by remember { mutableStateOf(target?.password ?: "") }
    var isShared by remember(target?.id, canShareWithOthers) {
        mutableStateOf(
            if (!canShareWithOthers) false else (target?.isShared ?: true),
        )
    }

    val focusRequester = remember { FocusRequester() }
    val scrollState = rememberScrollState()
    var isClosing by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) { delay(150); focusRequester.safeRequestFocus() }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(DialogBackdropScrim)
            .focusProperties {
                exit = { if (isClosing) FocusRequester.Default else FocusRequester.Cancel }
            }
            .focusGroup()
            .handleSettingBackKey { isClosing = true; onDismiss() },
        contentAlignment = Alignment.Center
    ) {
        ThemedDialogSurface(width = 540.dp) {
            Column(
                modifier = Modifier
                    .heightIn(max = 500.dp)
            ) {
                Text(
                    if (target != null) context.getString(R.string.setting_text_316ae6027c15) else context.getString(R.string.setting_text_42f4f354170e),
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(bottom = 20.dp)
                )

                Column(
                    modifier = Modifier.verticalScroll(scrollState),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            context.getString(R.string.setting_text_c689f4f91b72),
                            style = MaterialTheme.typography.labelMedium,
                            color = colors.textSecondary
                        )
                        DialogTextField(
                            value = name,
                            onValueChange = { name = it },
                            placeholder = context.getString(R.string.setting_text_955a7a1e52b4),
                            focusRequester = focusRequester
                        )
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            context.getString(R.string.setting_text_eaba6fa7d534),
                            style = MaterialTheme.typography.labelMedium,
                            color = colors.textSecondary
                        )
                        DialogTextField(
                            value = ip,
                            onValueChange = { ip = it },
                            placeholder = context.getString(R.string.setting_text_160663e97e98)
                        )
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            context.getString(R.string.setting_text_32824544f057),
                            style = MaterialTheme.typography.labelMedium,
                            color = colors.textSecondary
                        )
                        DialogTextField(
                            value = port,
                            onValueChange = { port = it },
                            placeholder = context.getString(R.string.setting_text_d69fe8fb7a20)
                        )
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            context.getString(R.string.setting_text_476ae561eaeb),
                            style = MaterialTheme.typography.labelMedium,
                            color = colors.textSecondary
                        )
                        DialogTextField(
                            value = user,
                            onValueChange = { user = it },
                            placeholder = context.getString(R.string.setting_text_7d25d9bcaa8b)
                        )
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            context.getString(R.string.setting_text_a9694dc2e83b),
                            style = MaterialTheme.typography.labelMedium,
                            color = colors.textSecondary
                        )
                        DialogTextField(
                            value = password,
                            onValueChange = { password = it },
                            placeholder = context.getString(R.string.setting_text_a9694dc2e83b),
                            isPassword = true
                        )
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        val shareValue = stringResource(
                            if (isShared) R.string.smb_share_badge_shared else R.string.smb_share_badge_private,
                        )
                        SettingItem(
                            title = stringResource(R.string.smb_share_toggle_label),
                            value = shareValue,
                            icon = if (isShared) Icons.Default.Group else Icons.Default.Lock,
                            enabled = canShareWithOthers,
                            onClick = {
                                if (canShareWithOthers) {
                                    isShared = !isShared
                                }
                            },
                        )
                        if (!canShareWithOthers) {
                            Text(
                                text = stringResource(R.string.smb_share_owner_only_hint),
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.textMuted,
                                modifier = Modifier.padding(horizontal = 8.dp),
                            )
                        }
                    }

                    // ★ 究極の解決策: ボタンをスクロールコンテナの中に移動！
                    // これにより、パスワード欄から「下キー」を押すとシステムが自然にスクロールしてボタンへ移動してくれます。
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 12.dp, bottom = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        DialogActionButton(DialogActionRole.Secondary, { isClosing = true; onDismiss() }, Modifier.weight(1f)) { Text(stringResource(R.string.setting_text_269b0f92e460)) }
                        DialogActionButton(DialogActionRole.Primary, onClick = {
                                if (name.isNotBlank() && ip.isNotBlank()) {
                                    isClosing = true
                                    val id = target?.id ?: java.util.UUID.randomUUID().toString()
                                    val effectiveShared = if (canShareWithOthers) isShared else false
                                    val effectiveOwnerId = target?.ownerProfileId ?: ownerProfileId
                                    onConfirm(
                                        SmbServer(
                                            id = id,
                                            name = name,
                                            ip = ip,
                                            port = port,
                                            user = user,
                                            password = password,
                                            isShared = effectiveShared,
                                            ownerProfileId = effectiveOwnerId,
                                        ),
                                    )
                                }
                            }, modifier = Modifier.weight(1f),
                            enabled = name.isNotBlank() && ip.isNotBlank()
                        ) { Text(if (target != null) context.getString(R.string.setting_text_fadf24dbc5a9) else context.getString(R.string.setting_text_aec344de806d)) }
                    }
                }
            }
        }
    }
}

@Composable
fun SelectionDialog(
    title: String,
    options: List<Pair<String, String>>,
    current: String,
    onDismiss: () -> Unit,
    onSelect: (String) -> Unit
) {
    val colors = KomorebiTheme.colors
    val targetIndex = remember(options, current) {
        options.indexOfFirst { it.second == current }.let { if (it >= 0) it else 0 }
    }
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = targetIndex)

    var isClosing by remember { mutableStateOf(false) }
    val initialFocusRequester = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        delay(150)
        initialFocusRequester.safeRequestFocus("SelectionDialog_Initial")
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(DialogBackdropScrim)
            .focusProperties {
                exit = { if (isClosing) FocusRequester.Default else FocusRequester.Cancel }
            }
            .focusGroup()
            .handleSettingBackKey { isClosing = true; onDismiss() },
        contentAlignment = Alignment.Center
    ) {
        ThemedDialogSurface(width = 420.dp) {
            Text(
                title,
                style = MaterialTheme.typography.headlineSmall,
                color = colors.textPrimary,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(bottom = 16.dp)
            )
            LazyColumn(
                state = listState,
                contentPadding = PaddingValues(horizontal = 4.dp, vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.heightIn(max = 400.dp)
            ) {
                itemsIndexed(
                    options,
                    key = { index, (_, value) -> "${value}_$index" },
                    contentType = { _, _ -> "selection_option" },
                ) { index, (label, value) ->
                    val isSelected = value == current
                    val focusModifier =
                        if (index == targetIndex) Modifier.focusRequester(
                            initialFocusRequester
                        ) else Modifier
                    SelectionDialogItem(
                        label = label,
                        isSelected = isSelected,
                        onClick = { isClosing = true; onSelect(value) },
                        modifier = focusModifier
                    )
                }

                // ★ 予防対応: LazyColumnの中にボタンを格納
                item {
                    Spacer(Modifier.height(8.dp))
                    DialogActionButton(
                        DialogActionRole.Secondary,
                        onClick = { isClosing = true; onDismiss() },
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text(stringResource(R.string.setting_text_269b0f92e460)) }
                }
            }
        }
    }
}

@Composable
fun SelectionDialogItem(
    label: String,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = KomorebiTheme.colors
    val interactionSource = remember { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()
    val shape = RoundedCornerShape(TvCardRadiusListRow)

    Surface(
        onClick = onClick,
        modifier = modifier.fillMaxWidth().testTag("selection-item-$label"),
        interactionSource = interactionSource,
        colors = ClickableSurfaceDefaults.colors(
            containerColor = if (isSelected) colors.accentSoft else Color.Transparent,
            focusedContainerColor = colors.surface2,
            contentColor = colors.textPrimary,
            focusedContentColor = colors.textPrimary
        ),
        border = ClickableSurfaceDefaults.border(
            border = if (isSelected) Border(BorderStroke(1.dp, colors.borderSubtle), shape = shape) else Border.None,
            focusedBorder = Border(BorderStroke(TvCardFocusBorderWidth, colors.accent), shape = shape),
        ),
        shape = ClickableSurfaceDefaults.shape(shape),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.0f)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = if (isSelected || isFocused) FontWeight.SemiBold else FontWeight.Normal,
                modifier = Modifier.weight(1f),
                color = colors.textPrimary
            )
            if (isSelected) {
                Icon(
                    Icons.Default.Check,
                    null,
                    modifier = Modifier.size(20.dp),
                    tint = colors.accent
                )
            } else Spacer(Modifier.size(20.dp))
        }
    }
}

@Composable
fun MultiSelectionDialog(
    title: String,
    options: List<Pair<String, String>>,
    currentSelections: Set<String>,
    onDismiss: () -> Unit,
    onConfirm: (Set<String>) -> Unit
) {
    val colors = KomorebiTheme.colors
    var selections by remember { mutableStateOf(currentSelections) }
    val listState = rememberLazyListState()
    var isClosing by remember { mutableStateOf(false) }
    val initialFocusRequester = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        awaitNextFrame(); try {
        initialFocusRequester.requestFocus()
    } catch (e: Exception) {
    }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(DialogBackdropScrim)
            .focusProperties {
                exit = { if (isClosing) FocusRequester.Default else FocusRequester.Cancel }
            }
            .focusGroup()
            .handleSettingBackKey { isClosing = true; onDismiss() },
        contentAlignment = Alignment.Center
    ) {
        ThemedDialogSurface(width = 460.dp) {
            Text(
                title,
                style = MaterialTheme.typography.headlineSmall,
                color = colors.textPrimary,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(bottom = 16.dp)
            )
            LazyColumn(
                state = listState,
                contentPadding = PaddingValues(horizontal = 4.dp, vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.heightIn(max = 350.dp)
            ) {
                itemsIndexed(
                    options,
                    key = { index, (_, value) -> "${value}_$index" },
                    contentType = { _, _ -> "multi_selection_option" },
                ) { index, (label, value) ->
                    val isSelected = selections.contains(value)
                    val focusModifier =
                        if (index == 0) Modifier.focusRequester(initialFocusRequester) else Modifier
                    MultiSelectionDialogItem(
                        label = label,
                        isSelected = isSelected,
                        onClick = {
                            selections =
                                if (isSelected) selections - value else selections + value
                        },
                        modifier = focusModifier
                    )
                }

                // ★ 予防対応: LazyColumnの中にボタンを格納
                item {
                    Spacer(Modifier.height(16.dp))
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        DialogActionButton(
                            DialogActionRole.Secondary,
                            onClick = { isClosing = true; onDismiss() },
                            modifier = Modifier.weight(1f),
                        ) { Text(stringResource(R.string.setting_text_269b0f92e460)) }
                        DialogActionButton(
                            DialogActionRole.Primary,
                            onClick = { isClosing = true; onConfirm(selections) },
                            modifier = Modifier.weight(1f),
                        ) { Text(stringResource(R.string.setting_text_c02292dd5945), fontWeight = FontWeight.Bold) }
                    }
                }
            }
        }
    }
}

@Composable
fun MultiSelectionDialogItem(
    label: String,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = KomorebiTheme.colors
    val interactionSource = remember { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()
    val shape = RoundedCornerShape(TvCardRadiusListRow)

    Surface(
        onClick = onClick,
        modifier = modifier.fillMaxWidth().testTag("multi-selection-item-$label"),
        interactionSource = interactionSource,
        colors = ClickableSurfaceDefaults.colors(
            containerColor = if (isSelected) colors.accentSoft else Color.Transparent,
            focusedContainerColor = colors.surface2,
            contentColor = colors.textPrimary,
            focusedContentColor = colors.textPrimary
        ),
        border = ClickableSurfaceDefaults.border(
            border = if (isSelected) Border(BorderStroke(1.dp, colors.borderSubtle), shape = shape) else Border.None,
            focusedBorder = Border(BorderStroke(TvCardFocusBorderWidth, colors.accent), shape = shape),
        ),
        shape = ClickableSurfaceDefaults.shape(shape),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.0f)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = if (isSelected) Icons.Default.CheckBox else Icons.Default.CheckBoxOutlineBlank,
                contentDescription = null,
                modifier = Modifier.size(24.dp),
                tint = if (isSelected) colors.accent else colors.textSecondary
            )
            Spacer(Modifier.width(16.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = if (isSelected || isFocused) FontWeight.SemiBold else FontWeight.Normal,
                modifier = Modifier.weight(1f),
                color = colors.textPrimary
            )
        }
    }
}

@Composable
fun ConfirmClearDialog(
    title: String,
    message: String,
    confirmButtonText: String? = null,
    confirmRole: DialogActionRole = DialogActionRole.Destructive,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    val colors = KomorebiTheme.colors
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) { awaitNextFrame(); focusRequester.safeRequestFocus() }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(DialogBackdropScrim)
            .focusProperties { exit = { FocusRequester.Cancel } }
            .focusGroup()
            .handleSettingBackKey { onDismiss() }, contentAlignment = Alignment.Center
    ) {
        ThemedDialogSurface(width = 420.dp) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    title,
                    style = MaterialTheme.typography.headlineSmall,
                    color = colors.textPrimary,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(16.dp))
                Text(
                    message,
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.textSecondary
                )
                Spacer(modifier = Modifier.height(28.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    DialogActionButton(DialogActionRole.Secondary, onDismiss, Modifier.weight(1f)) { Text(stringResource(R.string.appstrings_button_cancel)) }
                    DialogActionButton(
                        confirmRole,
                        onConfirm,
                        Modifier.weight(1f).focusRequester(focusRequester),
                    ) { Text(confirmButtonText ?: stringResource(R.string.appstrings_button_delete)) }
                }
            }
        }
    }
}

@Composable
fun GeminiSetupDialog(
    currentKey: String,
    serverIp: String,
    onStartServer: () -> Unit,
    onStopServer: () -> Unit,
    onDismiss: () -> Unit,
    onManualInputClick: () -> Unit,
    onDeleteKey: () -> Unit
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val colors = KomorebiTheme.colors
    var isClosing by remember { mutableStateOf(false) }
    val focusRequester = remember { FocusRequester() }

    DisposableEffect(Unit) { onStartServer(); onDispose { onStopServer() } }
    LaunchedEffect(Unit) { delay(150); focusRequester.safeRequestFocus() }

    val viewModel: SettingsViewModel = hiltViewModel()
    val setupState by viewModel.connectionSetupState.collectAsStateWithLifecycle()
    val serverUrl = setupState.session?.let { "http://$serverIp:8081/#${it.token}" }
    val qrBitmap = serverUrl?.let { rememberQrBitmap(content = it, size = 300, margin = 1) }
    val isKeySet = currentKey.isNotBlank() && currentKey.startsWith("AIza")

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(DialogBackdropScrim)
            .focusProperties {
                exit = { if (isClosing) FocusRequester.Default else FocusRequester.Cancel }
            }
            .focusGroup()
            .handleSettingBackKey { isClosing = true; onDismiss() }, contentAlignment = Alignment.Center
    ) {
        ThemedDialogSurface(width = 680.dp) {
            Column(verticalArrangement = Arrangement.spacedBy(20.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        Icons.Default.AutoAwesome,
                        null,
                        tint = colors.accent,
                        modifier = Modifier.size(28.dp)
                    )
                    Spacer(Modifier.width(12.dp))
                    Text(
                        context.getString(R.string.setting_text_89e6270cb5e1),
                        style = MaterialTheme.typography.headlineSmall,
                        color = colors.textPrimary,
                        fontWeight = FontWeight.Bold
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(28.dp),
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                if (isKeySet) Icons.Default.CheckCircle else Icons.Default.Warning,
                                null,
                                tint = if (isKeySet) Color(0xFF34A853) else Color(0xFFFFB300),
                                modifier = Modifier.size(22.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                if (isKeySet) context.getString(R.string.setting_text_d438a5e4cc65) else context.getString(R.string.setting_text_79aacc634aa7),
                                style = MaterialTheme.typography.titleMedium,
                                color = colors.textPrimary,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Text(
                            context.getString(R.string.setting_text_15cad5165385),
                            color = colors.textSecondary,
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        DialogUrlBox(
                            url = serverUrl ?: context.getString(R.string.setting_text_ea70e7f54290),
                            label = context.getString(R.string.setting_text_740d4ebdb66c),
                        )
                    }
                    DialogQrCard(
                        bitmap = qrBitmap,
                        contentDescription = "QR Code",
                        size = 212.dp,
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                ) {
                    DialogActionButton(
                        DialogActionRole.Secondary,
                        onClick = { isClosing = true; onDismiss() },
                        modifier = Modifier.focusRequester(focusRequester)
                    ) { Text(if (isKeySet) context.getString(R.string.setting_text_3da5c1855151) else context.getString(R.string.setting_text_269b0f92e460)) }
                    Spacer(Modifier.width(16.dp))
                    if (isKeySet) {
                        DialogActionButton(
                            DialogActionRole.Destructive,
                            onClick = { isClosing = true; onDeleteKey() },
                        ) { Text(stringResource(R.string.setting_text_5d8c5bf60436)) }
                    } else {
                        DialogActionButton(
                            DialogActionRole.Primary,
                            onClick = { isClosing = true; onManualInputClick() },
                        ) { Text(stringResource(R.string.setting_text_a11e26856aa4)) }
                    }
                }
            }
        }
    }
}

@Composable
fun rememberQrBitmap(content: String, size: Int, margin: Int = 1): androidx.compose.ui.graphics.ImageBitmap? {
    return remember(content, size, margin) {
        try {
            val bitMatrix = QRCodeWriter().encode(
                content,
                BarcodeFormat.QR_CODE,
                size,
                size,
                mapOf(EncodeHintType.MARGIN to margin)
            )
            val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.RGB_565)
            for (x in 0 until size) for (y in 0 until size) bmp.setPixel(
                x,
                y,
                if (bitMatrix.get(
                        x,
                        y
                    )
                ) android.graphics.Color.BLACK else android.graphics.Color.WHITE
            )
            bmp.asImageBitmap()
        } catch (e: Exception) {
            null
        }
    }
}
