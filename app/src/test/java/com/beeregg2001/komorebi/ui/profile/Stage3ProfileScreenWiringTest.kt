package com.beeregg2001.komorebi.ui.profile

import moe.huggy.honorebi.ui.setting.ConnectionField
import android.app.Application
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.printToString
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.beeregg2001.komorebi.R
import com.beeregg2001.komorebi.data.ConnectionSource
import com.beeregg2001.komorebi.data.network.HeaderProfile
import com.beeregg2001.komorebi.data.profile.ProfileHonomiAccount
import com.beeregg2001.komorebi.data.profile.ProfileJellyfinAccount
import com.beeregg2001.komorebi.data.profile.ProfileRegistry
import com.beeregg2001.komorebi.data.profile.UserProfile
import com.beeregg2001.komorebi.ui.home.LauncherNavRail
import com.beeregg2001.komorebi.ui.home.LauncherTab
import com.beeregg2001.komorebi.ui.home.LauncherTabController
import com.beeregg2001.komorebi.ui.main.MainRootState
import com.beeregg2001.komorebi.ui.main.isMainSystemReady
import com.beeregg2001.komorebi.ui.setting.ConnectionItemIndex
import com.beeregg2001.komorebi.ui.setting.ConnectionSettingsContent
import com.beeregg2001.komorebi.ui.setting.ProfileSettingsContent
import com.beeregg2001.komorebi.ui.setting.ProfileSettingsItemIndex
import com.beeregg2001.komorebi.ui.setting.SettingFocusRequesters
import com.beeregg2001.komorebi.ui.setting.SettingPreferences
import com.beeregg2001.komorebi.ui.setting.SettingsCategory
import com.beeregg2001.komorebi.ui.setting.SmbManualInputDialog
import com.beeregg2001.komorebi.ui.setting.buildSettingSidebarRows
import com.beeregg2001.komorebi.ui.theme.KomorebiTheme
import com.beeregg2001.komorebi.data.smb.SmbServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [28], qualifiers = "ja-rJP-w960dp-h540dp-land")
class Stage3ProfileScreenWiringTest {

    @get:Rule
    val compose = createComposeRule()

    private val context: Application
        get() = ApplicationProvider.getApplicationContext()

    @Test
    fun mainRootState_startupGateAndPickerBlockOverlaysAndAllowSystemReady() {
        val state = MainRootState().apply {
            isDataReady = true
            isSplashFinished = true
            hasAppliedStartupTab = true
        }

        // Before gate opens or picker opens
        assertFalse(state.hasUpgradeTourBlockingOverlay(isSettingsInitialized = true, isProfileGateLocked = false))
        assertFalse(state.hasRemoteKeyBlockingOverlay(showMainContent = true, isProfileGateLocked = false))
        assertFalse(
            isMainSystemReady(
                state = state,
                isSettingsInitialized = true,
                startupChannelSetting = "LAST_WATCHED",
                tifBackend = false,
                isChannelLoading = false,
                hasAnyChannels = true,
                isProfileGateLocked = false,
            ),
        )

        // While gate locked
        assertTrue(state.hasUpgradeTourBlockingOverlay(isSettingsInitialized = true, isProfileGateLocked = true))
        assertTrue(state.hasRemoteKeyBlockingOverlay(showMainContent = true, isProfileGateLocked = true))
        assertTrue(
            isMainSystemReady(
                state = state,
                isSettingsInitialized = true,
                startupChannelSetting = "LAST_WATCHED",
                tifBackend = false,
                isChannelLoading = false,
                hasAnyChannels = true,
                isProfileGateLocked = true,
            ),
        )

        // While picker is open (in-app or startup gate)
        state.openProfilePicker(ProfilePickerMode.IN_APP_SWITCHER)
        assertTrue(state.isProfilePickerOpen)
        assertTrue(state.hasUpgradeTourBlockingOverlay(isSettingsInitialized = true))
        assertTrue(state.hasRemoteKeyBlockingOverlay(showMainContent = true))
        state.closeProfilePicker()
        assertFalse(state.isProfilePickerOpen)
    }

    @Test
    fun launcherNavRail_placesProfileBetweenLastTabAndSettingsWhilePreservingTopEdge() {
        val controller = LauncherTabController(
            initialTab = LauncherTab.HOME,
            initialVisibleTabs = listOf(LauncherTab.HOME, LauncherTab.LIVE),
        )
        val upEdgeRequester = FocusRequester()
        val settingsRequester = FocusRequester()
        val profileRequester = FocusRequester()
        val profile = UserProfile(id = "p1", name = "Taro", isOwner = true)
        var profilePickerOpened = 0

        compose.setContent {
            KomorebiTheme {
                Column {
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("top-strip-entry")
                            .focusRequester(upEdgeRequester)
                            .focusable(),
                    )
                    Row {
                        LauncherNavRail(
                            controller = controller,
                            isEpgJumping = false,
                            upEdgeFocusRequester = upEdgeRequester,
                            settingsItemFocusRequester = settingsRequester,
                            activeProfile = profile,
                            profileItemFocusRequester = profileRequester,
                            onOpenProfilePicker = { profilePickerOpened++ },
                            onTabFocused = { controller.selectTab(it) },
                            onOpenSettings = {},
                            onHasFocusChanged = {},
                            onBack = {},
                        )
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("home-content")
                                .focusRequester(controller.contentRequester(LauncherTab.HOME))
                                .focusable(),
                        )
                    }
                }
            }
        }

        // Top edge untouched
        compose.onNodeWithTag("launcher-tab-home").requestFocus().assertIsFocused()
        compose.onNodeWithTag("launcher-tab-home").performKeyInput { pressKey(Key.DirectionUp) }
        compose.onNodeWithTag("top-strip-entry").assertIsFocused()

        // Home -> Down -> Live -> Down -> Profile item -> Down -> Settings -> Up -> Profile item
        compose.onNodeWithTag("launcher-tab-home").requestFocus().assertIsFocused()
        compose.onNodeWithTag("launcher-tab-home").performKeyInput { pressKey(Key.DirectionDown) }
        compose.onNodeWithTag("launcher-tab-live").assertIsFocused()
        compose.onNodeWithTag("launcher-tab-live").performKeyInput { pressKey(Key.DirectionDown) }
        compose.onNodeWithTag("launcher-rail-profile").assertIsFocused()
        compose.onNodeWithTag("launcher-rail-profile").performKeyInput { pressKey(Key.DirectionDown) }
        compose.onNodeWithTag("launcher-rail-settings").assertIsFocused()
        compose.onNodeWithTag("launcher-rail-settings").performKeyInput { pressKey(Key.DirectionUp) }
        compose.onNodeWithTag("launcher-rail-profile").assertIsFocused()

        // Clicking profile item opens profile picker
        compose.onNodeWithTag("launcher-rail-profile").performKeyInput { pressKey(Key.DirectionCenter) }
        assertEquals(1, profilePickerOpened)
    }

    @Test
    fun launcherNavRail_hidesProfileSwitcherWhenSingleUserAndConnectsLastTabToSettings() {
        val controller = LauncherTabController(
            initialTab = LauncherTab.HOME,
            initialVisibleTabs = listOf(LauncherTab.HOME, LauncherTab.LIVE),
        )
        val upEdgeRequester = FocusRequester()
        val settingsRequester = FocusRequester()
        val profile = UserProfile(id = "p1", name = "Taro", isOwner = true)

        compose.setContent {
            KomorebiTheme {
                Column {
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("top-strip-entry")
                            .focusRequester(upEdgeRequester)
                            .focusable(),
                    )
                    Row {
                        LauncherNavRail(
                            controller = controller,
                            isEpgJumping = false,
                            upEdgeFocusRequester = upEdgeRequester,
                            settingsItemFocusRequester = settingsRequester,
                            activeProfile = profile,
                            showProfileSwitcher = false,
                            onTabFocused = { controller.selectTab(it) },
                            onOpenSettings = {},
                            onHasFocusChanged = {},
                            onBack = {},
                        )
                    }
                }
            }
        }

        compose.onNodeWithTag("launcher-rail-profile").assertDoesNotExist()
        compose.onNodeWithTag("launcher-tab-home").requestFocus().assertIsFocused()
        compose.onNodeWithTag("launcher-tab-home").performKeyInput { pressKey(Key.DirectionDown) }
        compose.onNodeWithTag("launcher-tab-live").assertIsFocused()
        compose.onNodeWithTag("launcher-tab-live").performKeyInput { pressKey(Key.DirectionDown) }
        compose.onNodeWithTag("launcher-rail-settings").assertIsFocused()
        compose.onNodeWithTag("launcher-rail-settings").performKeyInput { pressKey(Key.DirectionUp) }
        compose.onNodeWithTag("launcher-tab-live").assertIsFocused()
    }

    @Test
    fun settingsSidebarAndFocusRequesters_placeProfileAfterConnection() {
        assertEquals(SettingsCategory.GENERAL, SettingsCategory.SIDEBAR_ORDER[0])
        assertEquals(SettingsCategory.CONNECTION, SettingsCategory.SIDEBAR_ORDER[1])
        assertEquals(SettingsCategory.PROFILE, SettingsCategory.SIDEBAR_ORDER[2])
        val rows = buildSettingSidebarRows(showDebug = false)
        assertEquals(SettingsCategory.GENERAL, rows[0].category)
        assertEquals(SettingsCategory.CONNECTION, rows[1].category)
        assertEquals(SettingsCategory.PROFILE, rows[2].category)
        assertEquals(R.string.profile_settings_category, rows[2].titleRes)

        val requesters = SettingFocusRequesters()
        assertEquals(ProfileSettingsItemIndex.COUNT, requesters.itemRequesters(SettingsCategory.PROFILE).size)
        assertEquals(
            requesters.itemRequesters(SettingsCategory.PROFILE)[0],
            requesters.initialContentRequester(SettingsCategory.PROFILE),
        )
    }

    @Test
    fun profileSettingsContent_hidesSwitchRowInSingleUserAndKeepsInitialRequesterAttached() {
        val owner = UserProfile(id = "default", name = "Owner", isOwner = true)
        val registry = ProfileRegistry(activeProfileId = owner.id, profiles = listOf(owner))
        val requesters = SettingFocusRequesters()
        val itemRs = requesters.itemRequesters(SettingsCategory.PROFILE)

        compose.setContent {
            KomorebiTheme {
                Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                    ProfileSettingsContent(
                        registry = registry,
                        activeProfile = owner,
                        itemRs = itemRs,
                        sidebarR = remember { FocusRequester() },
                        onClick = {},
                        onSwitchProfile = {},
                        onEditProfile = {},
                        onOpenHonomiAccount = {},
                        onOpenJellyfinAccount = {},
                        onOpenSmbSettings = {},
                        onToggleStartupBehavior = {},
                        onAddProfile = {},
                    )
                }
            }
        }

        compose.onNodeWithText(context.getString(R.string.profile_settings_switch)).assertDoesNotExist()
        compose.runOnIdle {
            requesters.initialContentRequester(SettingsCategory.PROFILE)!!.requestFocus()
        }
        compose.onNodeWithText(context.getString(R.string.profile_settings_edit_current)).assertIsFocused()
            .performKeyInput { pressKey(Key.DirectionDown) }
        compose.onNode(hasText(context.getString(R.string.profile_service_honomitv)) and hasClickAction())
            .assertIsFocused()
            .performKeyInput { pressKey(Key.DirectionUp) }
        compose.onNodeWithText(context.getString(R.string.profile_settings_edit_current)).assertIsFocused()
    }

    @Test
    fun profilePickerScreen_disablesTileFocusWhenBlockedAndRestoresLastTileAndManageMode() {
        compose.mainClock.autoAdvance = false
        val p1 = UserProfile(id = "p1", name = "Alice", isOwner = true)
        val p2 = UserProfile(id = "p2", name = "Bob", isOwner = false)
        var isBlocked by mutableStateOf(false)

        compose.setContent {
            KomorebiTheme {
                ProfilePickerScreen(
                    mode = ProfilePickerMode.IN_APP_SWITCHER,
                    profiles = listOf(p1, p2),
                    activeProfileId = p1.id,
                    isBlockedByChildDialog = isBlocked,
                    onSelectProfile = {},
                    onAddProfile = {},
                    onEditProfile = {},
                    onBack = {},
                )
            }
        }

        compose.mainClock.advanceTimeBy(150)
        compose.waitForIdle()
        compose.onNodeWithTag("profile-picker-tile-p1").assertIsFocused()

        // Move focus to p2, then block with child dialog
        compose.onNodeWithTag("profile-picker-tile-p1").performKeyInput { pressKey(Key.DirectionRight) }
        compose.mainClock.advanceTimeBy(50)
        compose.waitForIdle()
        compose.onNodeWithTag("profile-picker-tile-p2").assertIsFocused()

        compose.runOnIdle { isBlocked = true }
        compose.mainClock.advanceTimeBy(50)
        compose.waitForIdle()
        compose.onNodeWithTag("profile-picker-tile-p1").requestFocus()
        compose.onNodeWithTag("profile-picker-tile-p1").assertIsNotFocused()
        compose.onNodeWithTag("profile-picker-manage-btn").requestFocus()
        compose.onNodeWithTag("profile-picker-manage-btn").assertIsNotFocused()

        // Unblock: restores focus to p2 (lastFocusedTileRequester), not p1
        compose.runOnIdle { isBlocked = false }
        compose.mainClock.advanceTimeByFrame()
        compose.mainClock.advanceTimeBy(200)
        compose.waitForIdle()
        compose.onNodeWithTag("profile-picker-tile-p2").assertIsFocused()

        // Move Down to Manage button, click it -> enters Manage mode and focuses tile row (p2)
        compose.onNodeWithTag("profile-picker-tile-p2").performKeyInput { pressKey(Key.DirectionDown) }
        compose.mainClock.advanceTimeBy(50)
        compose.waitForIdle()
        compose.onNodeWithTag("profile-picker-manage-btn").assertIsFocused()
            .performKeyInput { pressKey(Key.DirectionCenter) }
        compose.mainClock.advanceTimeBy(200)
        compose.waitForIdle()
        compose.onNodeWithText(context.getString(R.string.profile_picker_done)).assertIsDisplayed()
        compose.onNodeWithTag("profile-picker-tile-p2").assertIsFocused()
        compose.onNodeWithText(context.getString(R.string.profile_service_none)).assertDoesNotExist()
    }

    @Test
    fun profilePicker_resolvesPreviewThemePerFocusedProfile() {
        val huggy = UserProfile(
            id = "huggy",
            name = "huggy",
            isOwner = true,
            preferences = com.beeregg2001.komorebi.data.profile.ProfileUiPreferences(appTheme = "SPRING"),
        )
        val aka = UserProfile(
            id = "aka",
            name = "赤",
            isOwner = false,
            preferences = com.beeregg2001.komorebi.data.profile.ProfileUiPreferences(appTheme = "MONOTONE"),
        )

        // When active profile is "aka" (MONOTONE) and focus moves to "huggy" (SPRING), preview SPRING.
        val huggyTheme = resolveProfilePreviewTheme(
            focusedProfile = huggy,
            activeProfileId = aka.id,
            activeThemeName = "MONOTONE",
            isAddTileFocused = false,
        )
        assertEquals(com.beeregg2001.komorebi.ui.theme.AppTheme.SPRING, huggyTheme)
        assertEquals("SPRING", resolveProfilePreviewSeason(huggyTheme))

        // When focusing active profile, live activeThemeName takes precedence over stale snapshot.
        val activeTheme = resolveProfilePreviewTheme(
            focusedProfile = aka,
            activeProfileId = aka.id,
            activeThemeName = "AUTUMN",
            isAddTileFocused = false,
        )
        assertEquals(com.beeregg2001.komorebi.ui.theme.AppTheme.AUTUMN, activeTheme)
        assertEquals("AUTUMN", resolveProfilePreviewSeason(activeTheme))
    }

    @Test
    fun profileAvatarManager_rejectsKonomiDefaultSilhouetteHashAndAllowsCustomAvatar() {
        val customBytes = ByteArray(128) { it.toByte() }
        assertFalse(com.beeregg2001.komorebi.data.profile.ProfileAvatarManager.isKonomiDefaultAvatar(customBytes))
        val wrongContentSameSize = ByteArray(
            com.beeregg2001.komorebi.data.profile.ProfileAvatarManager.KONOMI_DEFAULT_AVATAR_SIZE_BYTES.toInt(),
        ) { 0x5A }
        assertFalse(com.beeregg2001.komorebi.data.profile.ProfileAvatarManager.isKonomiDefaultAvatar(wrongContentSameSize))
    }

    @Test
    fun profileEditDialog_avatarSubOverlayRestoresRowFocusAndCreateModeHasDirectActions() {
        var createdSwitchAndLink: Boolean? = null

        compose.setContent {
            KomorebiTheme {
                ProfileEditDialog(
                    existingProfile = null,
                    onCreated = { _, _, _, switchAndLink ->
                        createdSwitchAndLink = switchAndLink
                    },
                    onDismiss = {},
                )
            }
        }

        compose.mainClock.advanceTimeBy(150)
        compose.waitForIdle()
        compose.onNodeWithTag("profile-edit-name-row").assertIsFocused()

        // Move down to Avatar row, open AvatarCustomizeOverlay, verify background form cannot take focus, then close
        compose.onNodeWithTag("profile-edit-name-row").performKeyInput { pressKey(Key.DirectionDown) }
        compose.onNodeWithTag("profile-edit-avatar-row").assertIsFocused()
            .performKeyInput { pressKey(Key.DirectionCenter) }
        compose.mainClock.advanceTimeBy(150)
        compose.waitForIdle()

        compose.onNodeWithTag("profile-avatar-done-btn").assertIsDisplayed()
        compose.onNodeWithTag("profile-edit-name-row").requestFocus()
        compose.onNodeWithTag("profile-edit-name-row").assertIsNotFocused()

        compose.onNodeWithTag("profile-avatar-done-btn").requestFocus()
            .performKeyInput { pressKey(Key.DirectionCenter) }
        compose.mainClock.advanceTimeBy(300)
        compose.waitForIdle()
        // Focus restores directly to Avatar row (never jumps back to Name row)
        compose.onNodeWithTag("profile-edit-avatar-row").assertIsFocused()

        // Create mode exposes direct Cancel / Create Later / Create & Link buttons without follow-up overlay
        compose.onNodeWithTag("profile-edit-create-later-btn").assertIsDisplayed()
        compose.onNodeWithTag("profile-edit-create-link-btn").assertIsDisplayed()
    }

    @Test
    fun smbManualInputDialog_enforcesSharingRulesForOwnerVsNonOwner() {
        var savedServer by mutableStateOf<SmbServer?>(null)
        var canShare by mutableStateOf(false)

        compose.setContent {
            KomorebiTheme {
                SmbManualInputDialog(
                    target = SmbServer(
                        id = "smb-1",
                        name = "NAS",
                        ip = "192.168.1.50",
                        port = "445",
                        user = "guest",
                        password = "",
                        isShared = true,
                        ownerProfileId = "default",
                    ),
                    onDismiss = {},
                    onConfirm = { savedServer = it },
                    canShareWithOthers = canShare,
                    ownerProfileId = "child-1",
                )
            }
        }

        // Non-owner: locked to private + shows owner-only hint
        compose.onNodeWithText(context.getString(R.string.smb_share_owner_only_hint)).performScrollTo().assertIsDisplayed()
        compose.onNodeWithText(context.getString(R.string.smb_share_badge_private)).performScrollTo().assertIsDisplayed()
        compose.onNodeWithText(context.getString(R.string.setting_text_fadf24dbc5a9)).performScrollTo()
            .requestFocus().performKeyInput { pressKey(Key.DirectionCenter) }
        assertEquals(false, savedServer?.isShared)

        // Owner: defaults to shared when target.isShared is true, and can toggle to private
        savedServer = null
        compose.runOnIdle { canShare = true }
        compose.onNodeWithText(context.getString(R.string.smb_share_owner_only_hint)).assertDoesNotExist()
        compose.onNodeWithText(context.getString(R.string.smb_share_badge_shared)).performScrollTo().assertIsDisplayed()
        compose.onNodeWithText(context.getString(R.string.smb_share_badge_shared))
            .requestFocus().performKeyInput { pressKey(Key.DirectionCenter) }
        compose.onNodeWithText(context.getString(R.string.smb_share_badge_private)).assertIsDisplayed()
        compose.onNodeWithText(context.getString(R.string.smb_share_badge_private))
            .requestFocus().performKeyInput { pressKey(Key.DirectionCenter) }
        compose.onNodeWithText(context.getString(R.string.smb_share_badge_shared)).assertIsDisplayed()
        compose.onNodeWithText(context.getString(R.string.setting_text_fadf24dbc5a9)).performScrollTo()
            .requestFocus().performKeyInput { pressKey(Key.DirectionCenter) }
        assertEquals(true, savedServer?.isShared)
    }

    @Test
    fun connectionSettings_guardsSharedActionsAndAllowsDedicatedModeEditsFreely() {
        var guardRequests = 0
        var editedField: ConnectionField? = null
        var honomiAccountClicks = 0
        var headerSelectClicks = 0
        var honomiShared by mutableStateOf(true)
        var smbClicked: SmbServer? = null

        val sharedSmb = SmbServer("s1", "FamilyNAS", "192.168.1.10", "445", "", "", isShared = true, ownerProfileId = "default")
        val privateSmb = SmbServer("s2", "MyNAS", "192.168.1.11", "445", "", "", isShared = false, ownerProfileId = "child-1")

        val prefs = SettingPreferences(
            backendType = "KONOMITV",
            edcbIp = "",
            edcbPort = "4510",
            edcbHttpPort = "5510",
            epgStationIp = "",
            epgStationPort = "8888",
            konomiIp = "192.168.1.20",
            konomiPort = "7000",
            mirakurunIp = "",
            mirakurunPort = "40772",
            preferredSource = "KONOMITV",
            commentSpeed = "1.0",
            commentFontSize = "1.0",
            commentOpacity = "1.0",
            commentMaxLines = "0",
            commentDefaultDisplay = "ON",
            liveQuality = "1080p-60fps",
            videoQuality = "1080p-60fps",
            liveSubtitleDefault = "ON",
            videoSubtitleDefault = "ON",
            subtitleFont = "default",
            subtitleCommentLayer = "CommentOnTop",
            audioOutputMode = "DOWNMIX",
            labAllowMirakurunDual = "OFF",
            postRecordingBatchList = emptyList(),
            geminiApiKey = "",
            enableAiNormalization = "OFF",
            pickupGenre = "アニメ",
            excludePaid = "OFF",
            lateNightWatchMode = "OFF",
            spoilerBlurEnabled = "OFF",
            jikkyoFestivalAlert = "OFF",
            cmPanicZapEnabled = "OFF",
            pickupTime = "自動",
            startupTab = "ホーム",
            startupChannel = "OFF",
            timeFormat = "24H",
            currentThemeName = "MONOTONE",
            defaultRecordListView = "LIST",
            hideSubChannels = false,
            hideLauncherAppLabels = false,
            hideAppsTab = false,
            launcherAppColumns = "AUTO",
            edcbRecordPlayMethod = "DIRECT",
            smbServerList = listOf(sharedSmb, privateSmb),
            epgColumnCount = "7",
            epgFontSizeScale = "1.0",
            epgVisibleHours = "6",
        )

        compose.setContent {
            KomorebiTheme {
                val scroll = rememberScrollState()
                val requesters = remember { List(ConnectionItemIndex.COUNT) { FocusRequester() } }
                val smbRs = remember { List(2) { FocusRequester() } }
                Column(Modifier.fillMaxSize().verticalScroll(scroll)) {
                    ConnectionSettingsContent(
                        prefs = prefs,
                        honomiUserName = null,
                        onHonomiAccountClick = { honomiAccountClicks++ },
                        onHonoLink = {},
                        honoLinkAvailable = false,
                        onAddSmbServer = {},
                        onSmbServerClick = { smbClicked = it },
                        smbItemRs = smbRs,
                        onSelectEdcbPlayMethod = {},
                        onEdit = { field, _ -> editedField = field },
                        onWebSetup = {},
                        onSelectBackend = {},
                        onRefreshTif = {},
                        onSelectSrc = {},
                        onEditCloudflareAccess = {},
                        itemRs = requesters,
                        sidebarR = remember { FocusRequester() },
                        scrollState = scroll,
                        isDialogOpen = false,
                        onClick = {},
                        hasMultipleProfiles = true,
                        isOwnerOrElevated = false,
                        honomiUseSharedServer = honomiShared,
                        honomiCustomHeaderProfileId = "hp1",
                        availableHeaderProfiles = listOf(HeaderProfile("hp1", "HomeCF", emptyList())),
                        onSelectHonomiCustomHeaderProfile = { headerSelectClicks++ },
                        onRequireOwnerGuard = { guardRequests++ },
                    )
                }
            }
        }

        // Shared SMB requires owner guard; private SMB opens directly
        compose.onNode(hasText("192.168.1.10 · ${context.getString(R.string.smb_share_badge_shared)}")).assertExists()
        compose.onNode(hasText("192.168.1.11 · ${context.getString(R.string.smb_share_badge_private)}")).assertExists()
        compose.onNode(hasText("FamilyNAS") and hasClickAction()).performScrollTo()
            .requestFocus().performKeyInput { pressKey(Key.DirectionCenter) }
        assertEquals(1, guardRequests)
        assertEquals(null, smbClicked)

        compose.onNode(hasText("MyNAS") and hasClickAction()).performScrollTo()
            .requestFocus().performKeyInput { pressKey(Key.DirectionCenter) }
        assertEquals(1, guardRequests)
        assertEquals(privateSmb, smbClicked)

        // Enter KonomiTV detail in shared mode: IP edit triggers owner guard, login works freely
        compose.onNode(hasText("KonomiTV") and !hasText("メインシステム") and hasClickAction()).performScrollTo()
            .requestFocus().performKeyInput { pressKey(Key.DirectionCenter) }
        compose.onNode(hasText(context.getString(R.string.profile_backend_use_shared)) and hasClickAction()).assertIsDisplayed()
        compose.onNode(hasText(context.getString(R.string.setting_text_b2197f34b8dd)) and hasClickAction()).performScrollTo()
            .requestFocus().performKeyInput { pressKey(Key.DirectionCenter) }
        assertEquals(2, guardRequests)
        assertEquals(null, editedField)

        compose.onNode(hasText(context.getString(R.string.setting_text_417181d1aebb)) and hasClickAction()).performScrollTo()
            .requestFocus().performKeyInput { pressKey(Key.DirectionCenter) }
        assertEquals(1, honomiAccountClicks)

        // Dedicated mode: IP edit works directly without owner guard & Header Profile selector appears
        compose.runOnIdle { honomiShared = false }
        compose.onNode(hasText(context.getString(R.string.profile_backend_use_dedicated)) and hasClickAction()).assertIsDisplayed()
        compose.onNode(hasText(context.getString(R.string.setting_text_b2197f34b8dd)) and hasClickAction()).performScrollTo()
            .requestFocus().performKeyInput { pressKey(Key.DirectionCenter) }
        assertEquals(2, guardRequests)
        assertEquals(ConnectionField.KONOMI_IP, editedField)

        compose.onNode(hasText(context.getString(R.string.profile_backend_header_profile)) and hasClickAction()).performScrollTo()
            .requestFocus().performKeyInput { pressKey(Key.DirectionCenter) }
        assertEquals(1, headerSelectClicks)
    }
}
