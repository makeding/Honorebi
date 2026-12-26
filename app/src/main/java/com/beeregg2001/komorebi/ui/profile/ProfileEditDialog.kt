@file:OptIn(
    androidx.tv.material3.ExperimentalTvMaterial3Api::class,
    androidx.compose.ui.ExperimentalComposeUiApi::class,
)

package com.beeregg2001.komorebi.ui.profile

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Star
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.beeregg2001.komorebi.R
import com.beeregg2001.komorebi.common.safeRequestFocusWithRetry
import com.beeregg2001.komorebi.data.profile.ProfileAvatarConfig
import com.beeregg2001.komorebi.data.profile.ProfileAvatarManager
import com.beeregg2001.komorebi.data.profile.ProfileAvatarSource
import com.beeregg2001.komorebi.data.profile.ProfilePinHasher
import com.beeregg2001.komorebi.data.profile.ProfilePinUpdate
import com.beeregg2001.komorebi.data.profile.UserProfile
import com.beeregg2001.komorebi.ui.components.DialogActionButton
import com.beeregg2001.komorebi.ui.components.DialogActionRole
import com.beeregg2001.komorebi.ui.components.DialogBackdropScrim
import com.beeregg2001.komorebi.ui.components.ThemedDialogSurface
import com.beeregg2001.komorebi.ui.setting.DialogTextField
import com.beeregg2001.komorebi.ui.setting.handleSettingBackKey
import com.beeregg2001.komorebi.ui.theme.KomorebiTheme
import com.beeregg2001.komorebi.ui.theme.TvCardFocusBorderWidth
import kotlinx.coroutines.delay
import java.io.File

private sealed interface EditSubOverlay {
    data object None : EditSubOverlay
    data object NameInput : EditSubOverlay
    data object PinActionChoice : EditSubOverlay
    data class PinDialog(val mode: ProfilePinDialogMode) : EditSubOverlay
    data object ConfirmDelete : EditSubOverlay
    data object ConfirmTransferOwnership : EditSubOverlay
    data object CreateFollowUpChoice : EditSubOverlay
}

@Composable
fun ProfileEditDialog(
    existingProfile: UserProfile? = null,
    avatarFile: File? = null,
    canTransferOwnership: Boolean = false,
    onVerifyPin: (profileId: String, rawPin: String) -> Boolean = { _, rawPin ->
        existingProfile?.pin?.let { ProfilePinHasher.verify(rawPin, it) } ?: false
    },
    pinCooldownRemainingSec: Int = 0,
    onCreated: (
        name: String,
        avatar: ProfileAvatarConfig,
        rawPin: String?,
        switchAndLinkNow: Boolean,
    ) -> Unit = { _, _, _, _ -> },
    onUpdated: (
        profileId: String,
        name: String,
        avatar: ProfileAvatarConfig,
        pinUpdate: ProfilePinUpdate,
    ) -> Unit = { _, _, _, _ -> },
    onDelete: (profileId: String) -> Unit = {},
    onTransferOwnership: (profileId: String) -> Unit = {},
    onDismiss: () -> Unit,
) {
    val colors = KomorebiTheme.colors
    val isCreateMode = existingProfile == null

    var name by remember(existingProfile?.id) { mutableStateOf(existingProfile?.name.orEmpty()) }
    var avatar by remember(existingProfile?.id) {
        mutableStateOf(existingProfile?.avatar ?: ProfileAvatarConfig())
    }
    var pendingPinUpdate by remember(existingProfile?.id) {
        mutableStateOf<ProfilePinUpdate>(ProfilePinUpdate.Keep)
    }
    var nameError by remember { mutableStateOf<String?>(null) }
    var subOverlay by remember { mutableStateOf<EditSubOverlay>(EditSubOverlay.None) }
    var isClosing by remember { mutableStateOf(false) }

    val hasEffectivePin = when (pendingPinUpdate) {
        ProfilePinUpdate.Keep -> existingProfile?.hasPin == true
        ProfilePinUpdate.Clear -> false
        is ProfilePinUpdate.Set -> true
    }

    val previewProfile = remember(existingProfile, name, avatar, hasEffectivePin) {
        (existingProfile ?: UserProfile(id = "draft_preview", name = "")).copy(
            name = name,
            avatar = avatar,
        )
    }

    val nameRowRequester = remember { FocusRequester() }
    val scrollState = rememberScrollState()
    val emptyNameErrorText = stringResource(R.string.profile_edit_name_empty_error)

    LaunchedEffect(subOverlay) {
        if (subOverlay == EditSubOverlay.None) {
            delay(80)
            nameRowRequester.safeRequestFocusWithRetry("ProfileEditDialog_NameRow")
        }
    }

    fun validateAndSave() {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) {
            nameError = emptyNameErrorText
            return
        }
        nameError = null
        if (existingProfile == null) {
            subOverlay = EditSubOverlay.CreateFollowUpChoice
        } else {
            isClosing = true
            onUpdated(existingProfile.id, trimmed, avatar, pendingPinUpdate)
        }
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(DialogBackdropScrim)
            .focusProperties {
                onExit = { if (!isClosing) cancelFocusChange() }
            }
            .focusGroup()
            .handleSettingBackKey(enabled = subOverlay == EditSubOverlay.None) {
                isClosing = true
                onDismiss()
            },
        contentAlignment = Alignment.Center,
    ) {
        val maxDialogHeight = maxHeight * 0.90f
        ThemedDialogSurface(
            width = 620.dp,
            modifier = Modifier.heightIn(max = maxDialogHeight),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(scrollState),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                // Header: Live avatar preview + dialog title
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    ProfileAvatarView(
                        profile = previewProfile,
                        size = 64.dp,
                        avatarFile = if (isCreateMode) null else avatarFile,
                        showPinBadge = hasEffectivePin,
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(
                                if (isCreateMode) R.string.profile_edit_create_title
                                else R.string.profile_edit_title,
                            ),
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold,
                            color = colors.textPrimary,
                        )
                        if (existingProfile?.isOwner == true) {
                            Spacer(Modifier.height(4.dp))
                            Box(
                                modifier = Modifier
                                    .background(colors.accentSoft, RoundedCornerShape(6.dp))
                                    .padding(horizontal = 8.dp, vertical = 2.dp),
                            ) {
                                Text(
                                    text = stringResource(R.string.profile_badge_owner),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = colors.accent,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                        }
                    }
                }

                // Name field row (opens D-Pad-friendly Input overlay)
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    EditRowSurface(
                        title = stringResource(R.string.profile_edit_name),
                        value = name.ifBlank { stringResource(R.string.profile_edit_name_placeholder) },
                        isPlaceholder = name.isBlank(),
                        modifier = Modifier.focusRequester(nameRowRequester),
                        onClick = { subOverlay = EditSubOverlay.NameInput },
                    )
                    if (nameError != null) {
                        Text(
                            text = nameError!!,
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.danger,
                            modifier = Modifier.padding(start = 6.dp),
                        )
                    }
                }

                // Avatar source selector (2x2 clean pill grid)
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = stringResource(R.string.profile_edit_avatar_source),
                        style = MaterialTheme.typography.labelLarge,
                        color = colors.textSecondary,
                    )
                    val sourceOptions = listOf(
                        ProfileAvatarSource.AUTO to R.string.profile_avatar_source_auto,
                        ProfileAvatarSource.HONOMI to R.string.profile_avatar_source_honomitv,
                        ProfileAvatarSource.JELLYFIN to R.string.profile_avatar_source_jellyfin,
                        ProfileAvatarSource.PRESET to R.string.profile_avatar_source_preset,
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        sourceOptions.chunked(2).forEach { rowOptions ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                rowOptions.forEach { (sourceValue, labelRes) ->
                                    val isSelected = avatar.source == sourceValue
                                    SelectableChip(
                                        label = stringResource(labelRes),
                                        isSelected = isSelected,
                                        modifier = Modifier.weight(1f),
                                        onClick = { avatar = avatar.copy(source = sourceValue) },
                                    )
                                }
                            }
                        }
                    }
                }

                // Preset colors (8 swatches)
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = stringResource(R.string.profile_edit_preset_color),
                        style = MaterialTheme.typography.labelLarge,
                        color = colors.textSecondary,
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        ProfileAvatarManager.presetColors.forEach { preset ->
                            val isSelected = avatar.presetColorId == preset.id
                            val swatchColor = Color(preset.colorHex)
                            val swatchShape = CircleShape
                            Surface(
                                onClick = { avatar = avatar.copy(presetColorId = preset.id) },
                                modifier = Modifier.size(38.dp),
                                shape = ClickableSurfaceDefaults.shape(swatchShape),
                                scale = ClickableSurfaceDefaults.scale(focusedScale = 1.12f),
                                colors = ClickableSurfaceDefaults.colors(
                                    containerColor = swatchColor,
                                    focusedContainerColor = swatchColor,
                                ),
                                border = ClickableSurfaceDefaults.border(
                                    border = if (isSelected) {
                                        Border(BorderStroke(2.dp, colors.textPrimary), shape = swatchShape)
                                    } else {
                                        Border(BorderStroke(1.dp, colors.borderSubtle), shape = swatchShape)
                                    },
                                    focusedBorder = Border(BorderStroke(2.5.dp, colors.accent), shape = swatchShape),
                                ),
                            ) {
                                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                    if (isSelected) {
                                        Icon(
                                            imageVector = Icons.Default.Check,
                                            contentDescription = null,
                                            tint = if (swatchColor.luminance() > 0.45f) Color(0xFF101318) else Color.White,
                                            modifier = Modifier.size(18.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Preset icons (8 choices)
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = stringResource(R.string.profile_edit_preset_icon),
                        style = MaterialTheme.typography.labelLarge,
                        color = colors.textSecondary,
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        ProfileAvatarManager.presetIconIds.forEach { iconId ->
                            val isSelected = avatar.presetIconId == iconId
                            val iconVector = resolvePresetIconVector(iconId)
                            val chipShape = RoundedCornerShape(10.dp)
                            Surface(
                                onClick = { avatar = avatar.copy(presetIconId = iconId) },
                                modifier = Modifier.size(42.dp),
                                shape = ClickableSurfaceDefaults.shape(chipShape),
                                scale = ClickableSurfaceDefaults.scale(focusedScale = 1.08f),
                                colors = ClickableSurfaceDefaults.colors(
                                    containerColor = if (isSelected) colors.accentSoft else colors.surface1,
                                    focusedContainerColor = colors.surface2,
                                    contentColor = if (isSelected) colors.accent else colors.textSecondary,
                                    focusedContentColor = colors.textPrimary,
                                ),
                                border = ClickableSurfaceDefaults.border(
                                    border = if (isSelected) {
                                        Border(BorderStroke(1.5.dp, colors.accent), shape = chipShape)
                                    } else {
                                        Border(BorderStroke(1.dp, colors.borderSubtle), shape = chipShape)
                                    },
                                    focusedBorder = Border(BorderStroke(TvCardFocusBorderWidth, colors.accent), shape = chipShape),
                                ),
                            ) {
                                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                    if (iconVector != null) {
                                        Icon(
                                            imageVector = iconVector,
                                            contentDescription = iconId,
                                            modifier = Modifier.size(20.dp),
                                        )
                                    } else {
                                        Text(
                                            text = "A",
                                            fontSize = 16.sp,
                                            fontWeight = FontWeight.Bold,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // PIN action row
                EditRowSurface(
                    title = stringResource(R.string.profile_edit_pin_action),
                    value = stringResource(
                        if (hasEffectivePin) R.string.profile_pin_locked_badge else R.string.profile_pin_not_set,
                    ),
                    leadingIcon = if (hasEffectivePin) Icons.Default.Lock else Icons.Default.LockOpen,
                    onClick = {
                        subOverlay = if (hasEffectivePin) {
                            EditSubOverlay.PinActionChoice
                        } else {
                            EditSubOverlay.PinDialog(ProfilePinDialogMode.SET_NEW)
                        }
                    },
                )

                // Owner transfer & Delete actions (Edit mode only, non-owner only)
                if (existingProfile != null && !existingProfile.isOwner) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        if (canTransferOwnership) {
                            DialogActionButton(
                                role = DialogActionRole.Secondary,
                                onClick = { subOverlay = EditSubOverlay.ConfirmTransferOwnership },
                                modifier = Modifier.weight(1f),
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Star,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = stringResource(R.string.profile_settings_set_as_owner),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        DialogActionButton(
                            role = DialogActionRole.Destructive,
                            onClick = { subOverlay = EditSubOverlay.ConfirmDelete },
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(
                                imageVector = Icons.Default.Delete,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = stringResource(R.string.profile_delete_button),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }

                // Bottom Save / Cancel buttons
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    DialogActionButton(
                        role = DialogActionRole.Secondary,
                        onClick = {
                            isClosing = true
                            onDismiss()
                        },
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(stringResource(R.string.components_cancel))
                    }
                    DialogActionButton(
                        role = DialogActionRole.Primary,
                        onClick = { validateAndSave() },
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(stringResource(R.string.components_save))
                    }
                }
            }
        }

        // Sub-overlays
        when (val overlay = subOverlay) {
            EditSubOverlay.None -> Unit

            EditSubOverlay.NameInput -> {
                ProfileNameInputOverlay(
                    initialValue = name,
                    onDismiss = { subOverlay = EditSubOverlay.None },
                    onConfirm = { newName ->
                        name = newName.trim()
                        if (name.isNotBlank()) nameError = null
                        subOverlay = EditSubOverlay.None
                    },
                )
            }

            EditSubOverlay.PinActionChoice -> {
                PinActionChoiceOverlay(
                    onChangePin = { subOverlay = EditSubOverlay.PinDialog(ProfilePinDialogMode.CHANGE) },
                    onRemovePin = { subOverlay = EditSubOverlay.PinDialog(ProfilePinDialogMode.REMOVE) },
                    onDismiss = { subOverlay = EditSubOverlay.None },
                )
            }

            is EditSubOverlay.PinDialog -> {
                ProfilePinDialog(
                    profile = previewProfile,
                    mode = overlay.mode,
                    avatarFile = if (isCreateMode) null else avatarFile,
                    cooldownRemainingSec = pinCooldownRemainingSec,
                    onVerifyCurrentPin = { rawPin ->
                        when (val currentUpdate = pendingPinUpdate) {
                            is ProfilePinUpdate.Set -> rawPin == currentUpdate.rawPin
                            ProfilePinUpdate.Clear -> false
                            ProfilePinUpdate.Keep -> existingProfile?.let {
                                onVerifyPin(it.id, rawPin)
                            } ?: false
                        }
                    },
                    onPinSet = { rawPin ->
                        pendingPinUpdate = ProfilePinUpdate.Set(rawPin)
                        subOverlay = EditSubOverlay.None
                    },
                    onPinRemoved = {
                        pendingPinUpdate = ProfilePinUpdate.Clear
                        subOverlay = EditSubOverlay.None
                    },
                    onDismiss = { subOverlay = EditSubOverlay.None },
                )
            }

            EditSubOverlay.ConfirmDelete -> {
                val target = existingProfile
                if (target != null) {
                    ConfirmOverlayDialog(
                        title = stringResource(R.string.profile_delete_button),
                        message = stringResource(R.string.profile_delete_confirm_message, target.name),
                        confirmLabel = stringResource(R.string.appstrings_button_delete),
                        confirmRole = DialogActionRole.Destructive,
                        onConfirm = {
                            isClosing = true
                            subOverlay = EditSubOverlay.None
                            onDelete(target.id)
                        },
                        onDismiss = { subOverlay = EditSubOverlay.None },
                    )
                }
            }

            EditSubOverlay.ConfirmTransferOwnership -> {
                val target = existingProfile
                if (target != null) {
                    ConfirmOverlayDialog(
                        title = stringResource(R.string.profile_settings_set_as_owner),
                        message = stringResource(R.string.profile_settings_set_as_owner_confirm, target.name),
                        confirmLabel = stringResource(R.string.appstrings_button_ok),
                        confirmRole = DialogActionRole.Primary,
                        onConfirm = {
                            isClosing = true
                            subOverlay = EditSubOverlay.None
                            onTransferOwnership(target.id)
                        },
                        onDismiss = { subOverlay = EditSubOverlay.None },
                    )
                }
            }

            EditSubOverlay.CreateFollowUpChoice -> {
                val rawPin = (pendingPinUpdate as? ProfilePinUpdate.Set)?.rawPin
                CreateFollowUpChoiceOverlay(
                    profile = previewProfile,
                    onSwitchAndLink = {
                        isClosing = true
                        subOverlay = EditSubOverlay.None
                        onCreated(name.trim(), avatar, rawPin, true)
                    },
                    onSetUpLater = {
                        isClosing = true
                        subOverlay = EditSubOverlay.None
                        onCreated(name.trim(), avatar, rawPin, false)
                    },
                    onDismiss = { subOverlay = EditSubOverlay.None },
                )
            }
        }
    }
}

@Composable
private fun EditRowSurface(
    title: String,
    value: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    isPlaceholder: Boolean = false,
    leadingIcon: androidx.compose.ui.graphics.vector.ImageVector? = null,
) {
    val colors = KomorebiTheme.colors
    val shape = RoundedCornerShape(10.dp)
    Surface(
        onClick = onClick,
        modifier = modifier.fillMaxWidth(),
        shape = ClickableSurfaceDefaults.shape(shape),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.01f),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = colors.surface1,
            focusedContainerColor = colors.surface2,
            contentColor = colors.textPrimary,
            focusedContentColor = colors.textPrimary,
        ),
        border = ClickableSurfaceDefaults.border(
            border = Border(BorderStroke(1.dp, colors.borderSubtle), shape = shape),
            focusedBorder = Border(BorderStroke(TvCardFocusBorderWidth, colors.accent), shape = shape),
        ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (leadingIcon != null) {
                Icon(
                    imageVector = leadingIcon,
                    contentDescription = null,
                    tint = colors.textSecondary,
                    modifier = Modifier.size(20.dp),
                )
                Spacer(Modifier.width(12.dp))
            }
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                color = colors.textPrimary,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = value,
                style = MaterialTheme.typography.bodyMedium,
                color = if (isPlaceholder) colors.textMuted else colors.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.width(6.dp))
            Icon(
                imageVector = Icons.Default.ChevronRight,
                contentDescription = null,
                tint = colors.textMuted,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

@Composable
private fun SelectableChip(
    label: String,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = KomorebiTheme.colors
    val shape = RoundedCornerShape(10.dp)
    Surface(
        onClick = onClick,
        modifier = modifier,
        shape = ClickableSurfaceDefaults.shape(shape),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.01f),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = if (isSelected) colors.accentSoft else colors.surface1,
            focusedContainerColor = colors.surface2,
            contentColor = if (isSelected) colors.accent else colors.textSecondary,
            focusedContentColor = colors.textPrimary,
        ),
        border = ClickableSurfaceDefaults.border(
            border = if (isSelected) {
                Border(BorderStroke(1.5.dp, colors.accent), shape = shape)
            } else {
                Border(BorderStroke(1.dp, colors.borderSubtle), shape = shape)
            },
            focusedBorder = Border(BorderStroke(TvCardFocusBorderWidth, colors.accent), shape = shape),
        ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodySmall,
                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (isSelected) {
                Icon(
                    imageVector = Icons.Default.Check,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                )
            }
        }
    }
}

@Composable
private fun ProfileNameInputOverlay(
    initialValue: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    val colors = KomorebiTheme.colors
    var text by remember { mutableStateOf(initialValue) }
    var errorText by remember { mutableStateOf<String?>(null) }
    val focusRequester = remember { FocusRequester() }
    val emptyError = stringResource(R.string.profile_edit_name_empty_error)
    var isClosing by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        delay(80)
        focusRequester.safeRequestFocusWithRetry("ProfileNameInputOverlay")
    }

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
            },
        contentAlignment = Alignment.Center,
    ) {
        ThemedDialogSurface(width = 480.dp) {
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Text(
                    text = stringResource(R.string.profile_edit_name),
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    color = colors.textPrimary,
                )
                DialogTextField(
                    value = text,
                    onValueChange = {
                        text = it
                        if (it.isNotBlank()) errorText = null
                    },
                    placeholder = stringResource(R.string.profile_edit_name_placeholder),
                    focusRequester = focusRequester,
                )
                if (errorText != null) {
                    Text(
                        text = errorText!!,
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.danger,
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    DialogActionButton(
                        role = DialogActionRole.Secondary,
                        onClick = {
                            isClosing = true
                            onDismiss()
                        },
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(stringResource(R.string.components_cancel))
                    }
                    DialogActionButton(
                        role = DialogActionRole.Primary,
                        onClick = {
                            if (text.isBlank()) {
                                errorText = emptyError
                            } else {
                                isClosing = true
                                onConfirm(text.trim())
                            }
                        },
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(stringResource(R.string.appstrings_button_ok))
                    }
                }
            }
        }
    }
}

@Composable
private fun PinActionChoiceOverlay(
    onChangePin: () -> Unit,
    onRemovePin: () -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = KomorebiTheme.colors
    val changeRequester = remember { FocusRequester() }
    var isClosing by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        delay(80)
        changeRequester.safeRequestFocusWithRetry("PinActionChoiceOverlay")
    }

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
            },
        contentAlignment = Alignment.Center,
    ) {
        ThemedDialogSurface(width = 420.dp) {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Text(
                    text = stringResource(R.string.profile_edit_pin_action),
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    color = colors.textPrimary,
                )
                DialogActionButton(
                    role = DialogActionRole.Primary,
                    onClick = {
                        isClosing = true
                        onChangePin()
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(changeRequester),
                ) {
                    Text(stringResource(R.string.profile_pin_change_title))
                }
                DialogActionButton(
                    role = DialogActionRole.Destructive,
                    onClick = {
                        isClosing = true
                        onRemovePin()
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(stringResource(R.string.profile_pin_remove_title))
                }
                DialogActionButton(
                    role = DialogActionRole.Secondary,
                    onClick = {
                        isClosing = true
                        onDismiss()
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(stringResource(R.string.components_cancel))
                }
            }
        }
    }
}

@Composable
private fun ConfirmOverlayDialog(
    title: String,
    message: String,
    confirmLabel: String,
    confirmRole: DialogActionRole,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = KomorebiTheme.colors
    val cancelRequester = remember { FocusRequester() }
    var isClosing by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        delay(80)
        cancelRequester.safeRequestFocusWithRetry("ConfirmOverlayDialog")
    }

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
            },
        contentAlignment = Alignment.Center,
    ) {
        ThemedDialogSurface(width = 460.dp) {
            Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    color = colors.textPrimary,
                )
                Text(
                    text = message,
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.textSecondary,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    DialogActionButton(
                        role = DialogActionRole.Secondary,
                        onClick = {
                            isClosing = true
                            onDismiss()
                        },
                        modifier = Modifier
                            .weight(1f)
                            .focusRequester(cancelRequester),
                    ) {
                        Text(stringResource(R.string.components_cancel))
                    }
                    DialogActionButton(
                        role = confirmRole,
                        onClick = {
                            isClosing = true
                            onConfirm()
                        },
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(confirmLabel)
                    }
                }
            }
        }
    }
}

@Composable
private fun CreateFollowUpChoiceOverlay(
    profile: UserProfile,
    onSwitchAndLink: () -> Unit,
    onSetUpLater: () -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = KomorebiTheme.colors
    val primaryRequester = remember { FocusRequester() }
    var isClosing by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        delay(80)
        primaryRequester.safeRequestFocusWithRetry("CreateFollowUpChoiceOverlay")
    }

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
            },
        contentAlignment = Alignment.Center,
    ) {
        ThemedDialogSurface(width = 480.dp) {
            Column(
                verticalArrangement = Arrangement.spacedBy(18.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                ProfileAvatarView(
                    profile = profile,
                    size = 64.dp,
                )
                Text(
                    text = profile.name,
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    color = colors.textPrimary,
                )
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    DialogActionButton(
                        role = DialogActionRole.Primary,
                        onClick = {
                            isClosing = true
                            onSwitchAndLink()
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusRequester(primaryRequester),
                    ) {
                        Text(stringResource(R.string.profile_create_switch_and_link))
                    }
                    DialogActionButton(
                        role = DialogActionRole.Secondary,
                        onClick = {
                            isClosing = true
                            onSetUpLater()
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(stringResource(R.string.profile_create_later))
                    }
                }
            }
        }
    }
}
