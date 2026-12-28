@file:OptIn(
    androidx.tv.material3.ExperimentalTvMaterial3Api::class,
    androidx.compose.ui.ExperimentalComposeUiApi::class,
)

package com.beeregg2001.komorebi.ui.setting

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Login
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.PersonOutline
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.SwitchAccount
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.beeregg2001.komorebi.R
import com.beeregg2001.komorebi.data.profile.MAX_PROFILES
import com.beeregg2001.komorebi.data.profile.ProfileRegistry
import com.beeregg2001.komorebi.data.profile.ProfileStartupBehavior
import com.beeregg2001.komorebi.data.profile.UserProfile
import com.beeregg2001.komorebi.ui.profile.ProfileAvatarView
import com.beeregg2001.komorebi.ui.theme.KomorebiTheme
import com.beeregg2001.komorebi.ui.theme.TvCardFocusBorderWidth
import com.beeregg2001.komorebi.ui.theme.tnum
import com.beeregg2001.komorebi.viewmodel.SmbServer
import java.io.File

internal object ProfileSettingsItemIndex {
    const val SWITCH_PROFILE = 0
    const val EDIT_CURRENT = 1
    const val HONOMI_ACCOUNT = 2
    const val JELLYFIN_ACCOUNT = 3
    const val SMB_SHORTCUT = 4
    const val STARTUP_BEHAVIOR = 5
    const val PICKER_ALLOW_ADD = 6
    const val PICKER_ALLOW_GUEST = 7
    const val ADD_PROFILE = 8
    const val COUNT = 9
}

@Composable
fun ProfileSettingsContent(
    registry: ProfileRegistry,
    activeProfile: UserProfile,
    visibleSmbServers: List<SmbServer> = emptyList(),
    avatarFiles: Map<String, File> = emptyMap(),
    itemRs: List<FocusRequester>,
    memberItemRs: List<FocusRequester> = remember(registry.profiles.size) {
        List(registry.profiles.size) { FocusRequester() }
    },
    sidebarR: FocusRequester,
    onClick: (FocusRequester) -> Unit,
    onSwitchProfile: () -> Unit,
    onEditProfile: (UserProfile) -> Unit,
    onOpenHonomiAccount: () -> Unit,
    onOpenJellyfinAccount: () -> Unit,
    onOpenSmbSettings: () -> Unit,
    onToggleStartupBehavior: () -> Unit,
    onToggleAllowAddProfileOnPicker: () -> Unit = {},
    onToggleAllowGuestMode: () -> Unit = {},
    onAddProfile: () -> Unit,
) {
    val colors = KomorebiTheme.colors
    val profiles = registry.profiles
    val canAddProfile = profiles.size < MAX_PROFILES

    @Composable
    fun fixedRow(
        index: Int,
        title: String,
        value: String,
        icon: ImageVector,
        up: FocusRequester,
        down: FocusRequester,
        enabled: Boolean = true,
        action: () -> Unit,
    ) {
        SettingItem(
            title = title,
            value = value,
            icon = icon,
            enabled = enabled,
            modifier = Modifier
                .focusRequester(itemRs[index])
                .focusProperties {
                    left = sidebarR
                    this.up = up
                    this.down = down
                },
            onClick = {
                onClick(itemRs[index])
                action()
            },
        )
    }

    Column(verticalArrangement = Arrangement.spacedBy(24.dp)) {
        Text(
            text = stringResource(R.string.profile_settings_category),
            style = MaterialTheme.typography.headlineMedium,
            color = colors.textPrimary,
            fontWeight = FontWeight.Bold,
        )

        // Section 1: Current Profile summary card + quick actions
        val showSwitchProfile = profiles.size > 1 || activeProfile.isGuest
        // Reuse itemRs[0] for EDIT_CURRENT in single-user mode so SettingNavigationController.initialContentRequester(PROFILE)
        // always targets an attached FocusRequester.
        val editCurrentIndex = if (showSwitchProfile) {
            ProfileSettingsItemIndex.EDIT_CURRENT
        } else {
            ProfileSettingsItemIndex.SWITCH_PROFILE
        }
        val guestReadonlyLabel = stringResource(R.string.profile_guest_settings_readonly)
        SettingsSection(stringResource(R.string.profile_settings_current_section)) {
            CurrentProfileSummaryCard(
                profile = activeProfile,
                avatarFile = avatarFiles[activeProfile.id],
            )
            if (showSwitchProfile) {
                fixedRow(
                    index = ProfileSettingsItemIndex.SWITCH_PROFILE,
                    title = stringResource(R.string.profile_settings_switch),
                    value = if (activeProfile.isGuest) {
                        activeProfile.name
                    } else {
                        "${profiles.size} / $MAX_PROFILES"
                    },
                    icon = Icons.Default.SwitchAccount,
                    up = FocusRequester.Cancel,
                    down = itemRs[editCurrentIndex],
                    action = onSwitchProfile,
                )
            }
            fixedRow(
                index = editCurrentIndex,
                title = stringResource(R.string.profile_settings_edit_current),
                value = if (activeProfile.isGuest) guestReadonlyLabel else activeProfile.name,
                icon = Icons.Default.Edit,
                up = if (showSwitchProfile) itemRs[ProfileSettingsItemIndex.SWITCH_PROFILE] else FocusRequester.Cancel,
                down = itemRs[ProfileSettingsItemIndex.HONOMI_ACCOUNT],
                enabled = !activeProfile.isGuest,
                action = { onEditProfile(activeProfile) },
            )
        }

        // Section 2: Account links for active profile
        SettingsSection(stringResource(R.string.profile_settings_account_links)) {
            val honomiModeLabel = stringResource(
                if (activeProfile.honomiAccount.useSharedServer) {
                    R.string.profile_backend_use_shared
                } else {
                    R.string.profile_backend_use_dedicated
                },
            )
            val honomiUserLabel = activeProfile.honomiAccount.session?.userName?.takeIf { it.isNotBlank() }
                ?: stringResource(R.string.profile_service_none)
            fixedRow(
                index = ProfileSettingsItemIndex.HONOMI_ACCOUNT,
                title = stringResource(R.string.profile_service_honomitv),
                value = if (activeProfile.isGuest) guestReadonlyLabel else "$honomiModeLabel · $honomiUserLabel",
                icon = ImageVector.vectorResource(R.drawable.ic_konomitv_logo),
                up = itemRs[editCurrentIndex],
                down = itemRs[ProfileSettingsItemIndex.JELLYFIN_ACCOUNT],
                enabled = !activeProfile.isGuest,
                action = onOpenHonomiAccount,
            )

            val jfModeLabel = stringResource(
                if (activeProfile.jellyfinAccount.useSharedServer) {
                    R.string.profile_backend_use_shared
                } else {
                    R.string.profile_backend_use_dedicated
                },
            )
            val jfUserLabel = if (activeProfile.jellyfinAccount.isConfigured) {
                activeProfile.jellyfinAccount.username.ifBlank {
                    stringResource(R.string.setting_text_975e90dbbccd)
                }
            } else {
                stringResource(R.string.profile_service_none)
            }
            fixedRow(
                index = ProfileSettingsItemIndex.JELLYFIN_ACCOUNT,
                title = stringResource(R.string.profile_service_jellyfin),
                value = if (activeProfile.isGuest) guestReadonlyLabel else "$jfModeLabel · $jfUserLabel",
                icon = ImageVector.vectorResource(R.drawable.ic_jellyfin_logo),
                up = itemRs[ProfileSettingsItemIndex.HONOMI_ACCOUNT],
                down = itemRs[ProfileSettingsItemIndex.SMB_SHORTCUT],
                enabled = !activeProfile.isGuest,
                action = onOpenJellyfinAccount,
            )

            val privateSmbCount = visibleSmbServers.count { !it.effectiveShared }
            val sharedSmbCount = visibleSmbServers.count { it.effectiveShared }
            val smbValue = "${stringResource(R.string.smb_share_badge_private)}: $privateSmbCount · " +
                "${stringResource(R.string.smb_share_badge_shared)}: $sharedSmbCount"
            fixedRow(
                index = ProfileSettingsItemIndex.SMB_SHORTCUT,
                title = stringResource(R.string.setting_text_9bf4584fd8df),
                value = smbValue,
                icon = Icons.Default.Storage,
                up = itemRs[ProfileSettingsItemIndex.JELLYFIN_ACCOUNT],
                down = itemRs[ProfileSettingsItemIndex.STARTUP_BEHAVIOR],
                action = onOpenSmbSettings,
            )
        }

        // Section 3: Family members & startup behavior
        SettingsSection(stringResource(R.string.profile_settings_family_members)) {
            val firstMemberRequester = memberItemRs.firstOrNull() ?: FocusRequester.Cancel
            val startupLabel = stringResource(
                when (registry.startupBehavior) {
                    ProfileStartupBehavior.ASK_WHEN_MULTIPLE -> R.string.profile_settings_startup_ask_multiple
                    ProfileStartupBehavior.AUTO_ENTER_LAST -> R.string.profile_settings_startup_auto_last
                },
            )
            fixedRow(
                index = ProfileSettingsItemIndex.STARTUP_BEHAVIOR,
                title = stringResource(R.string.profile_settings_startup_behavior),
                value = startupLabel,
                icon = Icons.AutoMirrored.Filled.Login,
                up = itemRs[ProfileSettingsItemIndex.SMB_SHORTCUT],
                down = itemRs[ProfileSettingsItemIndex.PICKER_ALLOW_ADD],
                action = onToggleStartupBehavior,
            )

            fixedRow(
                index = ProfileSettingsItemIndex.PICKER_ALLOW_ADD,
                title = stringResource(R.string.profile_settings_picker_allow_add),
                value = stringResource(
                    if (registry.isAddProfileOnPickerEnabled) R.string.profile_option_on
                    else R.string.profile_option_off,
                ),
                icon = Icons.Default.PersonAdd,
                up = itemRs[ProfileSettingsItemIndex.STARTUP_BEHAVIOR],
                down = itemRs[ProfileSettingsItemIndex.PICKER_ALLOW_GUEST],
                action = onToggleAllowAddProfileOnPicker,
            )

            fixedRow(
                index = ProfileSettingsItemIndex.PICKER_ALLOW_GUEST,
                title = stringResource(R.string.profile_settings_picker_allow_guest),
                value = stringResource(
                    if (registry.isGuestModeEnabled) R.string.profile_option_on
                    else R.string.profile_option_off,
                ),
                icon = Icons.Default.PersonOutline,
                up = itemRs[ProfileSettingsItemIndex.PICKER_ALLOW_ADD],
                down = if (canAddProfile) {
                    itemRs[ProfileSettingsItemIndex.ADD_PROFILE]
                } else {
                    firstMemberRequester
                },
                action = onToggleAllowGuestMode,
            )

            fixedRow(
                index = ProfileSettingsItemIndex.ADD_PROFILE,
                title = stringResource(R.string.profile_picker_add),
                value = if (canAddProfile) {
                    ""
                } else {
                    stringResource(R.string.profile_picker_max_reached, MAX_PROFILES)
                },
                icon = Icons.Default.PersonAdd,
                enabled = canAddProfile,
                up = itemRs[ProfileSettingsItemIndex.PICKER_ALLOW_GUEST],
                down = firstMemberRequester,
                action = onAddProfile,
            )

            profiles.forEachIndexed { index, profile ->
                val requester = memberItemRs[index]
                val upRequester = when {
                    index > 0 -> memberItemRs[index - 1]
                    canAddProfile -> itemRs[ProfileSettingsItemIndex.ADD_PROFILE]
                    else -> itemRs[ProfileSettingsItemIndex.PICKER_ALLOW_GUEST]
                }
                val downRequester = memberItemRs.getOrNull(index + 1) ?: FocusRequester.Cancel

                ProfileMemberRow(
                    profile = profile,
                    isActive = profile.id == activeProfile.id,
                    avatarFile = avatarFiles[profile.id],
                    modifier = Modifier
                        .focusRequester(requester)
                        .focusProperties {
                            left = sidebarR
                            up = upRequester
                            down = downRequester
                        },
                    onClick = {
                        onClick(requester)
                        onEditProfile(profile)
                    },
                )
            }
        }
    }
}

@Composable
private fun CurrentProfileSummaryCard(
    profile: UserProfile,
    avatarFile: File?,
) {
    val colors = KomorebiTheme.colors
    val shape = RoundedCornerShape(12.dp)
    val servicesText = buildList {
        if (profile.honomiAccount.session != null) {
            add(stringResource(R.string.profile_service_honomitv))
        }
        if (profile.jellyfinAccount.isConfigured) {
            add(stringResource(R.string.profile_service_jellyfin))
        }
        if (isEmpty()) {
            add(stringResource(R.string.profile_service_none))
        }
    }.joinToString(" · ")

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 3.dp, vertical = 3.dp)
            .background(colors.surface1, shape)
            .border(1.dp, colors.borderSubtle, shape)
            .padding(horizontal = 20.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        ProfileAvatarView(
            profile = profile,
            size = 56.dp,
            avatarFile = avatarFile,
            showPinBadge = profile.hasPin,
        )
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = profile.name,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = colors.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (profile.isOwner) {
                    BadgePill(
                        text = stringResource(R.string.profile_badge_owner),
                        isAccent = true,
                    )
                }
                if (profile.hasPin) {
                    BadgePill(
                        text = stringResource(R.string.profile_pin_locked_badge),
                        isAccent = false,
                    )
                }
            }
            Text(
                text = servicesText,
                style = MaterialTheme.typography.bodyMedium,
                color = colors.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun ProfileMemberRow(
    profile: UserProfile,
    isActive: Boolean,
    avatarFile: File?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = KomorebiTheme.colors
    val interactionSource = remember { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()
    val itemShape = MaterialTheme.shapes.medium

    Surface(
        onClick = onClick,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 3.dp, vertical = 3.dp),
        interactionSource = interactionSource,
        colors = ClickableSurfaceDefaults.colors(
            containerColor = if (isActive) colors.accentSoft else colors.surface1,
            focusedContainerColor = colors.surface2,
            contentColor = colors.textPrimary,
            focusedContentColor = colors.textPrimary,
        ),
        border = ClickableSurfaceDefaults.border(
            border = Border(
                BorderStroke(1.dp, if (isActive) colors.accent.copy(alpha = 0.45f) else colors.borderSubtle),
                shape = itemShape,
            ),
            focusedBorder = Border(BorderStroke(TvCardFocusBorderWidth, colors.accent), shape = itemShape),
        ),
        shape = ClickableSurfaceDefaults.shape(itemShape),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.0f),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            ProfileAvatarView(
                profile = profile,
                size = 40.dp,
                avatarFile = avatarFile,
                showPinBadge = profile.hasPin,
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = profile.name,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = if (isActive || isFocused) FontWeight.SemiBold else FontWeight.Normal,
                    color = colors.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (profile.isOwner) {
                BadgePill(
                    text = stringResource(R.string.profile_badge_owner),
                    isAccent = true,
                )
            }
            if (profile.hasPin) {
                Icon(
                    imageVector = Icons.Default.Lock,
                    contentDescription = stringResource(R.string.profile_pin_locked_badge),
                    tint = colors.textSecondary,
                    modifier = Modifier.size(18.dp),
                )
            }
            Icon(
                imageVector = Icons.Default.ChevronRight,
                contentDescription = null,
                tint = if (isFocused) colors.accent else colors.textMuted,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

@Composable
private fun BadgePill(
    text: String,
    isAccent: Boolean,
) {
    val colors = KomorebiTheme.colors
    Box(
        modifier = Modifier
            .background(
                color = if (isAccent) colors.accentSoft else colors.surface2,
                shape = RoundedCornerShape(6.dp),
            )
            .border(
                width = 1.dp,
                color = if (isAccent) colors.accent.copy(alpha = 0.35f) else colors.borderSubtle,
                shape = RoundedCornerShape(6.dp),
            )
            .padding(horizontal = 8.dp, vertical = 2.dp),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall.tnum,
            color = if (isAccent) colors.accent else colors.textSecondary,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
        )
    }
}
