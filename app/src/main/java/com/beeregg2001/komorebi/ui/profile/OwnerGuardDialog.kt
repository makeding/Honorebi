@file:OptIn(
    androidx.tv.material3.ExperimentalTvMaterial3Api::class,
    androidx.compose.ui.ExperimentalComposeUiApi::class,
)

package com.beeregg2001.komorebi.ui.profile

import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.beeregg2001.komorebi.R
import com.beeregg2001.komorebi.common.safeRequestFocusWithRetry
import com.beeregg2001.komorebi.data.profile.ProfilePinHasher
import com.beeregg2001.komorebi.data.profile.UserProfile
import com.beeregg2001.komorebi.ui.components.DialogActionButton
import com.beeregg2001.komorebi.ui.components.DialogActionRole
import com.beeregg2001.komorebi.ui.components.DialogBackdropScrim
import com.beeregg2001.komorebi.ui.components.ThemedDialogSurface
import com.beeregg2001.komorebi.ui.setting.handleSettingBackKey
import com.beeregg2001.komorebi.ui.theme.KomorebiTheme
import kotlinx.coroutines.delay
import java.io.File

@Composable
fun OwnerGuardDialog(
    ownerProfile: UserProfile,
    avatarFile: File? = null,
    cooldownRemainingSec: Int = 0,
    onVerifyOwnerPin: (String) -> Boolean = { rawPin ->
        ProfilePinHasher.verify(rawPin, ownerProfile.pin)
    },
    onOwnerPinVerified: (String) -> Unit,
    onSwitchToOwner: () -> Unit,
    onDismiss: () -> Unit,
) {
    if (ownerProfile.hasPin) {
        ProfilePinDialog(
            profile = ownerProfile,
            mode = ProfilePinDialogMode.OWNER_ELEVATION,
            avatarFile = avatarFile,
            cooldownRemainingSec = cooldownRemainingSec,
            onVerifyCurrentPin = onVerifyOwnerPin,
            onVerified = onOwnerPinVerified,
            onDismiss = onDismiss,
        )
    } else {
        OwnerSwitchPromptDialog(
            ownerProfile = ownerProfile,
            avatarFile = avatarFile,
            onSwitchToOwner = onSwitchToOwner,
            onDismiss = onDismiss,
        )
    }
}

@Composable
private fun OwnerSwitchPromptDialog(
    ownerProfile: UserProfile,
    avatarFile: File?,
    onSwitchToOwner: () -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = KomorebiTheme.colors
    val primaryRequester = remember { FocusRequester() }
    var isClosing by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        delay(80)
        primaryRequester.safeRequestFocusWithRetry("OwnerSwitchPromptDialog")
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
            Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    ProfileAvatarView(
                        profile = ownerProfile,
                        size = 48.dp,
                        avatarFile = avatarFile,
                    )
                    Text(
                        text = stringResource(R.string.profile_owner_guard_title),
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        color = colors.textPrimary,
                    )
                }

                Text(
                    text = stringResource(R.string.profile_owner_guard_message, ownerProfile.name),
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
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(stringResource(R.string.components_cancel))
                    }
                    DialogActionButton(
                        role = DialogActionRole.Primary,
                        onClick = {
                            isClosing = true
                            onSwitchToOwner()
                        },
                        modifier = Modifier
                            .weight(1f)
                            .focusRequester(primaryRequester),
                    ) {
                        Text(stringResource(R.string.profile_owner_guard_switch_button))
                    }
                }
            }
        }
    }
}
