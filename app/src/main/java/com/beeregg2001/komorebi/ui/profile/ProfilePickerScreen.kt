@file:OptIn(
    androidx.tv.material3.ExperimentalTvMaterial3Api::class,
    androidx.compose.ui.ExperimentalComposeUiApi::class,
)

package com.beeregg2001.komorebi.ui.profile

import android.annotation.SuppressLint
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.PersonOutline
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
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
import com.beeregg2001.komorebi.common.safeRequestFocus
import com.beeregg2001.komorebi.common.safeRequestFocusWithRetry
import com.beeregg2001.komorebi.data.profile.GUEST_PROFILE_ID
import com.beeregg2001.komorebi.data.profile.MAX_PROFILES
import com.beeregg2001.komorebi.data.profile.UserProfile
import com.beeregg2001.komorebi.notification.LauncherMediaPillState
import com.beeregg2001.komorebi.ui.components.DialogActionButton
import com.beeregg2001.komorebi.ui.components.DialogActionRole
import com.beeregg2001.komorebi.ui.components.HonorebiMark
import com.beeregg2001.komorebi.ui.home.LauncherSystemStrip
import com.beeregg2001.komorebi.ui.home.homeConnectionFeedbackState
import com.beeregg2001.komorebi.ui.main.NetworkConnectionStatus
import com.beeregg2001.komorebi.ui.main.SeasonalDecor
import com.beeregg2001.komorebi.ui.setting.handleSettingBackKey
import com.beeregg2001.komorebi.ui.theme.AppTheme
import com.beeregg2001.komorebi.ui.theme.KomorebiTheme
import com.beeregg2001.komorebi.ui.theme.getSeasonalBackgroundBrush
import kotlinx.coroutines.delay
import java.io.File
import java.time.LocalTime

enum class ProfilePickerMode {
    STARTUP_GATE,
    IN_APP_SWITCHER,
}

private val PICKER_TILE_SIZE = 144.dp
private val PICKER_AVATAR_SIZE = 132.dp
private val PICKER_TILE_SHAPE = RoundedCornerShape(18.dp)
private val PICKER_FOCUS_BORDER_WIDTH = 3.dp
private const val PICKER_FOCUS_SCALE = 1.08f

internal fun resolveProfilePreviewTheme(
    focusedProfile: UserProfile?,
    activeProfileId: String,
    activeThemeName: String?,
    isAddTileFocused: Boolean,
): AppTheme {
    val themeKey = when {
        isAddTileFocused || focusedProfile == null -> activeThemeName
        focusedProfile.id == activeProfileId ->
            activeThemeName?.takeIf { it.isNotBlank() } ?: focusedProfile.preferences.appTheme
        else -> focusedProfile.preferences.appTheme
    }
    return runCatching { AppTheme.valueOf(themeKey ?: "MONOTONE") }
        .getOrDefault(AppTheme.MONOTONE)
}

internal fun resolveProfilePreviewSeason(theme: AppTheme): String = when (theme) {
    AppTheme.SPRING, AppTheme.SPRING_LIGHT -> "SPRING"
    AppTheme.SUMMER, AppTheme.SUMMER_LIGHT -> "SUMMER"
    AppTheme.AUTUMN, AppTheme.AUTUMN_LIGHT -> "AUTUMN"
    AppTheme.WINTER_DARK, AppTheme.WINTER_LIGHT -> "WINTER"
    AppTheme.KOMOREBI, AppTheme.KOMOREBI_DAY, AppTheme.KOMOREBI_NIGHT -> "KOMOREBI"
    AppTheme.KYLE, AppTheme.KYLE_DAY, AppTheme.KYLE_NIGHT -> "KYLE"
    else -> "DEFAULT"
}

@SuppressLint("NewApi")
@Composable
fun ProfilePickerScreen(
    mode: ProfilePickerMode,
    profiles: List<UserProfile>,
    activeProfileId: String,
    activeThemeName: String? = null,
    avatarFiles: Map<String, File> = emptyMap(),
    isBlockedByChildDialog: Boolean = false,
    onSelectProfile: (UserProfile) -> Unit,
    onSelectGuest: (() -> Unit)? = null,
    onAddProfile: () -> Unit,
    onEditProfile: (UserProfile) -> Unit,
    onBack: () -> Unit,
    timeFormat: String = "24H",
    networkConnectionStatus: NetworkConnectionStatus = NetworkConnectionStatus.Disconnected,
    hasBackendFailure: Boolean = false,
    isBackendRecoveryInProgress: Boolean = false,
    showInputSource: Boolean = false,
    showTopStatusBar: Boolean = true,
    onLaunchInputSourcePicker: (() -> Unit)? = null,
    onLaunchWifiSettings: (() -> Unit)? = null,
    onLaunchSystemSettings: (() -> Unit)? = null,
    onClockClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    var isManageMode by remember { mutableStateOf(false) }

    val profileIdsKey = remember(profiles) { profiles.map { it.id } }
    val tileRequesters = remember(profileIdsKey) {
        profiles.associate { it.id to FocusRequester() }
    }
    val guestTileRequester = remember { FocusRequester() }
    val addTileRequester = remember { FocusRequester() }
    val manageButtonRequester = remember { FocusRequester() }
    val stripMediaPillRequester = remember { FocusRequester() }
    val stripInputRequester = remember { FocusRequester() }
    val stripWifiRequester = remember { FocusRequester() }
    val stripSystemSettingsRequester = remember { FocusRequester() }
    val stripClockRequester = remember { FocusRequester() }
    val rowState = rememberLazyListState()

    val canAddProfile = profiles.size < MAX_PROFILES
    val showGuestTile = !isManageMode && onSelectGuest != null
    val effectiveShowInputSource = showInputSource && onLaunchInputSourcePicker != null
    val topBarEntryRequester = if (effectiveShowInputSource) {
        stripInputRequester
    } else {
        stripSystemSettingsRequester
    }
    val activeIndex = remember(profiles, activeProfileId, showGuestTile) {
        if (activeProfileId == GUEST_PROFILE_ID && showGuestTile) {
            profiles.size
        } else {
            profiles.indexOfFirst { it.id == activeProfileId }.coerceAtLeast(0)
        }
    }
    var hasDoneInitialFocus by remember { mutableStateOf(false) }
    var wasBlockedByChildDialog by remember { mutableStateOf(isBlockedByChildDialog) }
    var wasManageMode by remember { mutableStateOf(false) }
    var lastFocusedProfileId by remember { mutableStateOf<String?>(activeProfileId) }
    var lastFocusedWasGuestTile by remember { mutableStateOf(activeProfileId == GUEST_PROFILE_ID) }
    var lastFocusedWasAddTile by remember { mutableStateOf(false) }
    // Updated synchronously at top of composition so sibling focus-eviction during
    // LazyRow recomposition can never overwrite lastFocusedProfileId / lastFocusedWasAddTile.
    val isBlockedState = remember { mutableStateOf(isBlockedByChildDialog) }
    isBlockedState.value = isBlockedByChildDialog

    val lastFocusedTileRequester = remember(
        lastFocusedWasAddTile,
        lastFocusedWasGuestTile,
        lastFocusedProfileId,
        tileRequesters,
        showGuestTile,
        canAddProfile,
        activeProfileId,
    ) {
        when {
            lastFocusedWasAddTile && canAddProfile -> addTileRequester
            lastFocusedWasGuestTile && showGuestTile -> guestTileRequester
            lastFocusedProfileId != null && tileRequesters.containsKey(lastFocusedProfileId) ->
                tileRequesters.getValue(lastFocusedProfileId!!)
            else -> tileRequesters[activeProfileId]
                ?: profiles.firstOrNull()?.let { tileRequesters[it.id] }
                ?: if (showGuestTile) guestTileRequester else addTileRequester
        }
    }

    LaunchedEffect(isBlockedByChildDialog, profileIdsKey, activeProfileId) {
        if (isBlockedByChildDialog) {
            wasBlockedByChildDialog = true
            return@LaunchedEffect
        }
        val returningFromChildDialog = wasBlockedByChildDialog
        wasBlockedByChildDialog = false

        if (!hasDoneInitialFocus) {
            hasDoneInitialFocus = true
            if (profiles.isNotEmpty() || showGuestTile) {
                rowState.scrollToItem(activeIndex)
            }
            delay(60)
            val target = if (activeProfileId == GUEST_PROFILE_ID && showGuestTile) {
                guestTileRequester
            } else {
                tileRequesters[activeProfileId]
                    ?: profiles.firstOrNull()?.let { tileRequesters[it.id] }
                    ?: if (showGuestTile) guestTileRequester else addTileRequester
            }
            target.safeRequestFocusWithRetry("ProfilePicker_InitialFocus")
        } else if (returningFromChildDialog) {
            val targetIndex = when {
                lastFocusedWasAddTile && canAddProfile -> profiles.size + (if (showGuestTile) 1 else 0)
                lastFocusedWasGuestTile && showGuestTile -> profiles.size
                else -> profiles.indexOfFirst { it.id == lastFocusedProfileId }
                    .takeIf { it >= 0 }
                    ?: activeIndex
            }
            val resolvedIndex = targetIndex.coerceAtLeast(0)
            val isAlreadyVisible = rowState.layoutInfo.visibleItemsInfo.any { it.index == resolvedIndex }
            if (!isAlreadyVisible && (profiles.isNotEmpty() || showGuestTile || canAddProfile)) {
                rowState.scrollToItem(resolvedIndex)
            }
            delay(60)
            lastFocusedTileRequester.safeRequestFocusWithRetry("ProfilePicker_RestoreFocus")
        }
    }

    LaunchedEffect(isManageMode) {
        if (isManageMode && !wasManageMode && !isBlockedByChildDialog) {
            withFrameNanos { }
            lastFocusedTileRequester.safeRequestFocusWithRetry("ProfilePicker_EnterManageMode")
        }
        wasManageMode = isManageMode
    }

    val focusedProfile = remember(profiles, lastFocusedProfileId, activeProfileId) {
        profiles.firstOrNull { it.id == lastFocusedProfileId }
            ?: profiles.firstOrNull { it.id == activeProfileId }
            ?: profiles.firstOrNull()
    }
    val previewTheme = remember(
        focusedProfile,
        activeProfileId,
        activeThemeName,
        lastFocusedWasAddTile,
        lastFocusedWasGuestTile,
    ) {
        if (lastFocusedWasGuestTile) {
            AppTheme.MONOTONE
        } else {
            resolveProfilePreviewTheme(
                focusedProfile = focusedProfile,
                activeProfileId = activeProfileId,
                activeThemeName = activeThemeName,
                isAddTileFocused = lastFocusedWasAddTile,
            )
        }
    }

    KomorebiTheme(theme = previewTheme) {
        val colors = KomorebiTheme.colors
        val animatedBackground by animateColorAsState(
            targetValue = colors.background,
            animationSpec = tween(durationMillis = 280, easing = FastOutSlowInEasing),
            label = "picker_preview_background",
        )
        val previewSeason = remember(previewTheme) { resolveProfilePreviewSeason(previewTheme) }
        val previewTime = remember(previewTheme) { LocalTime.now() }

        Box(
            modifier = modifier
                .fillMaxSize()
                .background(animatedBackground)
                .focusGroup()
                .handleSettingBackKey(enabled = !isBlockedByChildDialog, usePreview = true) {
                    if (isManageMode) {
                        isManageMode = false
                        lastFocusedTileRequester.safeRequestFocus("ProfilePicker_ExitManageMode")
                    } else {
                        onBack()
                    }
                },
        ) {
            Crossfade(
                targetState = previewTheme,
                animationSpec = tween(durationMillis = 280, easing = FastOutSlowInEasing),
                label = "picker_preview_seasonal_overlay",
                modifier = Modifier.fillMaxSize(),
            ) { targetTheme ->
                KomorebiTheme(theme = targetTheme) {
                    val targetColors = KomorebiTheme.colors
                    val targetSeason = remember(targetTheme) { resolveProfilePreviewSeason(targetTheme) }
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(getSeasonalBackgroundBrush(targetTheme, previewTime)),
                    ) {
                        SeasonalDecor(
                            season = targetSeason,
                            isDark = targetColors.isDark,
                            modifier = Modifier.align(Alignment.BottomEnd),
                        )
                    }
                }
            }
            Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 48.dp, vertical = 36.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            // Top subtle brand mark + centered headline
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    HonorebiMark(
                        contentDescription = null,
                        modifier = Modifier.size(32.dp),
                    )
                    Text(
                        text = stringResource(R.string.app_name),
                        style = MaterialTheme.typography.titleMedium,
                        color = colors.textSecondary,
                        fontWeight = FontWeight.Medium,
                    )
                }
                Text(
                    text = stringResource(R.string.profile_picker_title),
                    style = MaterialTheme.typography.displaySmall,
                    color = colors.textPrimary,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                )
            }

            // Center horizontal row of profile tiles + optional "+ Add Profile" tile
            LazyRow(
                state = rowState,
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(28.dp, Alignment.CenterHorizontally),
                contentPadding = PaddingValues(horizontal = 48.dp, vertical = 24.dp),
                verticalAlignment = Alignment.Top,
            ) {
                itemsIndexed(
                    items = profiles,
                    key = { _, profile -> profile.id },
                ) { index, profile ->
                    val requester = tileRequesters[profile.id] ?: FocusRequester.Default
                    val leftRequester = if (index == 0) {
                        FocusRequester.Cancel
                    } else {
                        tileRequesters[profiles[index - 1].id] ?: FocusRequester.Default
                    }
                    val rightRequester = when {
                        index < profiles.lastIndex -> tileRequesters[profiles[index + 1].id] ?: FocusRequester.Default
                        showGuestTile -> guestTileRequester
                        canAddProfile -> addTileRequester
                        else -> FocusRequester.Cancel
                    }

                    ProfilePickerTile(
                        profile = profile,
                        avatarFile = avatarFiles[profile.id],
                        isManageMode = isManageMode,
                        isCurrentActive = mode == ProfilePickerMode.IN_APP_SWITCHER && profile.id == activeProfileId,
                        modifier = Modifier
                            .testTag("profile-picker-tile-${profile.id}")
                            .focusRequester(requester)
                            .focusProperties {
                                canFocus = !isBlockedByChildDialog
                                left = leftRequester
                                right = rightRequester
                                up = if (showTopStatusBar) topBarEntryRequester else FocusRequester.Cancel
                                down = manageButtonRequester
                            }
                            .onFocusChanged { focusState ->
                                if (focusState.isFocused && !isBlockedState.value) {
                                    lastFocusedProfileId = profile.id
                                    lastFocusedWasGuestTile = false
                                    lastFocusedWasAddTile = false
                                }
                            },
                        onClick = {
                            lastFocusedProfileId = profile.id
                            lastFocusedWasGuestTile = false
                            lastFocusedWasAddTile = false
                            if (isManageMode) {
                                onEditProfile(profile)
                            } else {
                                onSelectProfile(profile)
                            }
                        },
                    )
                }

                if (showGuestTile) {
                    item(key = "__guest_profile__") {
                        val leftRequester = profiles.lastOrNull()?.let { tileRequesters[it.id] }
                            ?: FocusRequester.Cancel
                        val rightRequester = if (canAddProfile) addTileRequester else FocusRequester.Cancel
                        GuestProfileTile(
                            isCurrentActive = mode == ProfilePickerMode.IN_APP_SWITCHER && activeProfileId == GUEST_PROFILE_ID,
                            modifier = Modifier
                                .testTag("profile-picker-guest-tile")
                                .focusRequester(guestTileRequester)
                                .focusProperties {
                                    canFocus = !isBlockedByChildDialog
                                    left = leftRequester
                                    right = rightRequester
                                    up = if (showTopStatusBar) topBarEntryRequester else FocusRequester.Cancel
                                    down = manageButtonRequester
                                }
                                .onFocusChanged { focusState ->
                                    if (focusState.isFocused && !isBlockedState.value) {
                                        lastFocusedWasGuestTile = true
                                        lastFocusedWasAddTile = false
                                    }
                                },
                            onClick = {
                                lastFocusedWasGuestTile = true
                                lastFocusedWasAddTile = false
                                onSelectGuest?.invoke()
                            },
                        )
                    }
                }

                if (canAddProfile) {
                    item(key = "__add_profile__") {
                        val leftRequester = if (showGuestTile) {
                            guestTileRequester
                        } else {
                            profiles.lastOrNull()?.let { tileRequesters[it.id] }
                                ?: FocusRequester.Cancel
                        }
                        AddProfileTile(
                            modifier = Modifier
                                .testTag("profile-picker-add-tile")
                                .focusRequester(addTileRequester)
                                .focusProperties {
                                    canFocus = !isBlockedByChildDialog
                                    left = leftRequester
                                    right = FocusRequester.Cancel
                                    up = if (showTopStatusBar) topBarEntryRequester else FocusRequester.Cancel
                                    down = manageButtonRequester
                                }
                                .onFocusChanged { focusState ->
                                    if (focusState.isFocused && !isBlockedState.value) {
                                        lastFocusedWasGuestTile = false
                                        lastFocusedWasAddTile = true
                                    }
                                },
                            onClick = {
                                lastFocusedWasGuestTile = false
                                lastFocusedWasAddTile = true
                                onAddProfile()
                            },
                        )
                    }
                }
            }

            // Bottom manage/done toggle button
            DialogActionButton(
                role = if (isManageMode) DialogActionRole.Primary else DialogActionRole.Secondary,
                onClick = { isManageMode = !isManageMode },
                modifier = Modifier
                    .testTag("profile-picker-manage-btn")
                    .focusRequester(manageButtonRequester)
                    .focusProperties {
                        canFocus = !isBlockedByChildDialog
                        up = lastFocusedTileRequester
                        down = FocusRequester.Cancel
                        left = FocusRequester.Cancel
                        right = FocusRequester.Cancel
                    },
            ) {
                Icon(
                    imageVector = if (isManageMode) Icons.Default.Check else Icons.Default.Edit,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = stringResource(
                        if (isManageMode) R.string.profile_picker_done
                        else R.string.profile_picker_manage,
                    ),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }

        if (showTopStatusBar) {
            val connectionFeedback = homeConnectionFeedbackState(
                networkAvailable = networkConnectionStatus.isAvailable,
                hasBackendFailure = hasBackendFailure,
                backendFailureReason = null,
                recoveryInProgress = isBackendRecoveryInProgress,
            )
            LauncherSystemStrip(
                timeFormat = timeFormat,
                mediaPillState = LauncherMediaPillState.None,
                showInputSource = effectiveShowInputSource,
                networkConnectionStatus = networkConnectionStatus,
                connectionFeedbackKind = connectionFeedback.kind,
                canTakeFocus = !isBlockedByChildDialog,
                returnPlayerFocusRequester = stripMediaPillRequester,
                inputSourceFocusRequester = stripInputRequester,
                wifiSettingsFocusRequester = stripWifiRequester,
                systemSettingsFocusRequester = stripSystemSettingsRequester,
                leftEdgeFocusRequester = FocusRequester.Cancel,
                downFocusRequester = lastFocusedTileRequester,
                onMediaPillClick = {},
                onLaunchInputSourcePicker = { onLaunchInputSourcePicker?.invoke() },
                onLaunchWifiSettings = { onLaunchWifiSettings?.invoke() },
                onLaunchSystemSettings = { onLaunchSystemSettings?.invoke() },
                onHasFocusChanged = {},
                onBack = { lastFocusedTileRequester.safeRequestFocus("ProfilePicker_StripBack") },
                clockFocusRequester = stripClockRequester,
                onClockClick = { onClockClick?.invoke() },
                isContentReady = true,
                showBell = false,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 12.dp, end = 24.dp),
            )
        }
        }
    }
}

@Composable
private fun GuestProfileTile(
    isCurrentActive: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = KomorebiTheme.colors
    val interactionSource = remember { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Surface(
            onClick = onClick,
            interactionSource = interactionSource,
            modifier = modifier
                .size(PICKER_TILE_SIZE)
                .graphicsLayer { clip = false },
            shape = ClickableSurfaceDefaults.shape(PICKER_TILE_SHAPE),
            scale = ClickableSurfaceDefaults.scale(focusedScale = PICKER_FOCUS_SCALE),
            colors = ClickableSurfaceDefaults.colors(
                containerColor = colors.surface1,
                focusedContainerColor = colors.surface2,
                contentColor = colors.textSecondary,
                focusedContentColor = colors.textPrimary,
            ),
            border = ClickableSurfaceDefaults.border(
                border = if (isCurrentActive) {
                    Border(BorderStroke(1.5.dp, colors.accent.copy(alpha = 0.55f)), shape = PICKER_TILE_SHAPE)
                } else {
                    Border(BorderStroke(1.dp, colors.borderSubtle), shape = PICKER_TILE_SHAPE)
                },
                focusedBorder = Border(
                    BorderStroke(PICKER_FOCUS_BORDER_WIDTH, colors.accent),
                    shape = PICKER_TILE_SHAPE,
                ),
            ),
        ) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Default.PersonOutline,
                    contentDescription = stringResource(R.string.profile_guest_name),
                    modifier = Modifier.size(48.dp),
                )
            }
        }

        Spacer(Modifier.height(14.dp))

        Text(
            text = stringResource(R.string.profile_guest_name),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = if (isFocused || isCurrentActive) FontWeight.Bold else FontWeight.Medium,
            color = if (isFocused) colors.textPrimary else colors.textSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            modifier = Modifier.width(156.dp),
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = stringResource(R.string.profile_guest_subtitle),
            style = MaterialTheme.typography.labelSmall,
            color = colors.textSecondary.copy(alpha = 0.8f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            modifier = Modifier.width(156.dp),
        )
    }
}

@Composable
private fun ProfilePickerTile(
    profile: UserProfile,
    avatarFile: File?,
    isManageMode: Boolean,
    isCurrentActive: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = KomorebiTheme.colors
    val interactionSource = remember { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Surface(
            onClick = onClick,
            interactionSource = interactionSource,
            modifier = modifier
                .size(PICKER_TILE_SIZE)
                .graphicsLayer { clip = false },
            shape = ClickableSurfaceDefaults.shape(PICKER_TILE_SHAPE),
            scale = ClickableSurfaceDefaults.scale(focusedScale = PICKER_FOCUS_SCALE),
            colors = ClickableSurfaceDefaults.colors(
                containerColor = colors.surface1,
                focusedContainerColor = colors.surface2,
                contentColor = colors.textPrimary,
                focusedContentColor = colors.textPrimary,
            ),
            border = ClickableSurfaceDefaults.border(
                border = if (isCurrentActive) {
                    Border(BorderStroke(1.5.dp, colors.accent.copy(alpha = 0.55f)), shape = PICKER_TILE_SHAPE)
                } else {
                    Border(BorderStroke(1.dp, colors.borderSubtle), shape = PICKER_TILE_SHAPE)
                },
                focusedBorder = Border(
                    BorderStroke(PICKER_FOCUS_BORDER_WIDTH, colors.accent),
                    shape = PICKER_TILE_SHAPE,
                ),
            ),
        ) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center,
            ) {
                ProfileAvatarView(
                    profile = profile,
                    size = PICKER_AVATAR_SIZE,
                    avatarFile = avatarFile,
                    shape = RoundedCornerShape(14.dp),
                    showPinBadge = profile.hasPin,
                    showEditOverlay = isManageMode,
                )
            }
        }

        Spacer(Modifier.height(14.dp))

        Text(
            text = profile.name,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = if (isFocused || isCurrentActive) FontWeight.Bold else FontWeight.Medium,
            color = if (isFocused) colors.textPrimary else colors.textSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            modifier = Modifier.width(156.dp),
        )
    }
}

@Composable
private fun AddProfileTile(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = KomorebiTheme.colors
    val interactionSource = remember { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Surface(
            onClick = onClick,
            interactionSource = interactionSource,
            modifier = modifier
                .size(PICKER_TILE_SIZE)
                .graphicsLayer { clip = false },
            shape = ClickableSurfaceDefaults.shape(PICKER_TILE_SHAPE),
            scale = ClickableSurfaceDefaults.scale(focusedScale = PICKER_FOCUS_SCALE),
            colors = ClickableSurfaceDefaults.colors(
                containerColor = colors.surface1,
                focusedContainerColor = colors.surface2,
                contentColor = colors.textSecondary,
                focusedContentColor = colors.textPrimary,
            ),
            border = ClickableSurfaceDefaults.border(
                border = Border(BorderStroke(1.dp, colors.borderSubtle), shape = PICKER_TILE_SHAPE),
                focusedBorder = Border(
                    BorderStroke(PICKER_FOCUS_BORDER_WIDTH, colors.accent),
                    shape = PICKER_TILE_SHAPE,
                ),
            ),
        ) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Default.Add,
                    contentDescription = stringResource(R.string.profile_picker_add),
                    modifier = Modifier.size(44.dp),
                )
            }
        }

        Spacer(Modifier.height(14.dp))

        Text(
            text = stringResource(R.string.profile_picker_add),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = if (isFocused) FontWeight.Bold else FontWeight.Medium,
            color = if (isFocused) colors.textPrimary else colors.textSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            modifier = Modifier.width(156.dp),
        )
    }
}
