package com.beeregg2001.komorebi.ui.setting

import android.app.Application
import androidx.activity.OnBackPressedDispatcher
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.printToString
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Button
import androidx.tv.material3.Text
import com.beeregg2001.komorebi.common.safeRequestFocus
import com.beeregg2001.komorebi.ui.home.LocalUpgradeTourActive
import com.beeregg2001.komorebi.ui.theme.KomorebiTheme
import kotlinx.coroutines.CoroutineScope
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [28], qualifiers = "w1280dp-h1080dp-land")
class SettingNavigationControllerTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun categoryFocusCoalescesAt200msInNormalModeAndBypassesDelayDuringUpgradeTour() {
        compose.mainClock.autoAdvance = false
        var tourActive by mutableStateOf(false)
        val renderedCategories = mutableListOf<SettingsCategory>()
        lateinit var controller: SettingNavigationController

        compose.setContent {
            KomorebiTheme {
                CompositionLocalProvider(LocalUpgradeTourActive provides tourActive) {
                    val destination = SettingsDestination.Default
                    controller = rememberSettingNavigationController(destination)
                    val sidebarRows = remember { buildSettingSidebarRows() }
                    val mainScrollState = rememberScrollState()
                    val sidebarScrollState = rememberScrollState()
                    val scope = rememberCoroutineScope()

                    SettingScaffold(
                        controller = controller,
                        destination = destination,
                        sidebarRows = sidebarRows,
                        mainScrollState = mainScrollState,
                        sidebarScrollState = sidebarScrollState,
                        onCloseDialog = { controller.closeDialog(scope) },
                        onBack = {},
                        categoryContent = { category ->
                            SideEffect { renderedCategories.add(category) }
                            Button(
                                onClick = {},
                                modifier = Modifier
                                    .testTag("content-${category.name}-0")
                                    .focusRequester(controller.focusRequesters.itemRequesters(category)[0]),
                            ) {
                                Text(category.name)
                            }
                        },
                    )
                }
            }
        }

        // Let initial focus settle on GENERAL.
        compose.mainClock.advanceTimeBy(500)
        compose.waitForIdle()
        assertEquals(SettingsCategory.GENERAL, controller.activeCategory)

        // Rapid scrub GENERAL -> CONNECTION -> DEEP_TV within 100ms.
        compose.onNodeWithText(org.robolectric.RuntimeEnvironment.getApplication().getString(com.beeregg2001.komorebi.R.string.appstrings_settings_category_connection)).requestFocus()
        compose.mainClock.advanceTimeBy(50)
        assertEquals(SettingsCategory.CONNECTION, controller.selectedCategory)
        assertEquals(SettingsCategory.GENERAL, controller.activeCategory)

        compose.onNodeWithText(org.robolectric.RuntimeEnvironment.getApplication().getString(com.beeregg2001.komorebi.R.string.appstrings_settings_category_deep_tv)).requestFocus()
        compose.mainClock.advanceTimeBy(150)
        assertEquals(SettingsCategory.DEEP_TV, controller.selectedCategory)
        assertEquals(SettingsCategory.GENERAL, controller.activeCategory)

        // Advancing past the 200ms coalesce window switches directly to DEEP_TV, skipping CONNECTION.
        compose.mainClock.advanceTimeBy(100)
        compose.waitForIdle()
        assertEquals(SettingsCategory.DEEP_TV, controller.activeCategory)
        assertFalse(SettingsCategory.CONNECTION in renderedCategories)

        // During Upgrade Tour, category switch bypasses the 200ms coalesce delay.
        compose.onNodeWithText(org.robolectric.RuntimeEnvironment.getApplication().getString(com.beeregg2001.komorebi.R.string.appstrings_settings_category_comment)).requestFocus()
        compose.mainClock.advanceTimeBy(50)
        assertEquals(SettingsCategory.COMMENT, controller.selectedCategory)
        assertEquals(SettingsCategory.DEEP_TV, controller.activeCategory)

        compose.runOnIdle { tourActive = true }
        compose.mainClock.advanceTimeByFrame()
        compose.mainClock.advanceTimeBy(50)
        compose.waitForIdle()
        assertEquals(SettingsCategory.COMMENT, controller.selectedCategory)
        assertEquals(SettingsCategory.COMMENT, controller.activeCategory)
    }

    @Test
    fun commitCategoryViaClickOrRightKeyImmediatelySwitchesPaneAndFocusesFirstContentItem() {
        compose.mainClock.autoAdvance = false
        lateinit var controller: SettingNavigationController

        compose.setContent {
            KomorebiTheme {
                val destination = SettingsDestination.Default
                controller = rememberSettingNavigationController(destination)
                val sidebarRows = remember { buildSettingSidebarRows() }
                val mainScrollState = rememberScrollState()
                val sidebarScrollState = rememberScrollState()
                val scope = rememberCoroutineScope()

                SettingScaffold(
                    controller = controller,
                    destination = destination,
                    sidebarRows = sidebarRows,
                    mainScrollState = mainScrollState,
                    sidebarScrollState = sidebarScrollState,
                    onCloseDialog = { controller.closeDialog(scope) },
                    onBack = {},
                    categoryContent = { category ->
                        Button(
                            onClick = {},
                            modifier = Modifier
                                .testTag("content-${category.name}-0")
                                .focusRequester(controller.focusRequesters.itemRequesters(category)[0]),
                        ) {
                            Text(category.name)
                        }
                    },
                )
            }
        }

        compose.mainClock.advanceTimeBy(500)
        compose.waitForIdle()

        // Focus PLAYBACK and press D-pad Right before the 200ms coalesce window elapses.
        val playbackNode = compose.onNodeWithText(org.robolectric.RuntimeEnvironment.getApplication().getString(com.beeregg2001.komorebi.R.string.appstrings_settings_category_playback))
        playbackNode.requestFocus()
        compose.mainClock.advanceTimeBy(50)
        assertEquals(SettingsCategory.GENERAL, controller.activeCategory)

        playbackNode.performKeyInput {
            keyDown(Key.DirectionRight)
            keyUp(Key.DirectionRight)
        }
        compose.mainClock.advanceTimeBy(80)
        compose.waitForIdle()
        assertEquals(SettingsCategory.PLAYBACK, controller.activeCategory)
        compose.onNodeWithTag("content-PLAYBACK-0").assertIsFocused()

        // Focus DISPLAY and trigger D-pad Center click before the 200ms coalesce window elapses.
        val displayNode = compose.onNodeWithText(org.robolectric.RuntimeEnvironment.getApplication().getString(com.beeregg2001.komorebi.R.string.setting_text_0edaedbe0739))
        displayNode.performScrollTo()
        displayNode.requestFocus()
        compose.mainClock.advanceTimeBy(50)
        assertEquals(SettingsCategory.PLAYBACK, controller.activeCategory)

        displayNode.performKeyInput {
            keyDown(Key.DirectionCenter)
            keyUp(Key.DirectionCenter)
        }
        compose.mainClock.advanceTimeBy(80)
        compose.waitForIdle()
        assertEquals(SettingsCategory.DISPLAY, controller.activeCategory)
        compose.onNodeWithTag("content-DISPLAY-0").assertIsFocused()
    }

    @Test
    fun displaySubpageReentersVisibleBackRowFromSidebar() {
        val context = org.robolectric.RuntimeEnvironment.getApplication()
        val sidebarTitle = context.getString(com.beeregg2001.komorebi.R.string.setting_text_0edaedbe0739)
        val appearanceTitle = context.getString(com.beeregg2001.komorebi.R.string.setting_text_a15a43bbc760)
        val backTitle = context.getString(com.beeregg2001.komorebi.R.string.setting_text_b1690615986f)
        compose.setContent {
            KomorebiTheme {
                val controller = remember { SettingNavigationController(SettingsCategory.DISPLAY) }
                val scroll = rememberScrollState()
                SettingScaffold(
                    controller = controller,
                    destination = SettingsDestination.Default,
                    sidebarRows = buildSettingSidebarRows().filter { it.category == SettingsCategory.DISPLAY },
                    mainScrollState = scroll,
                    sidebarScrollState = rememberScrollState(),
                    onCloseDialog = {},
                    onBack = {},
                    categoryContent = { category ->
                        val focus = controller.focusRequesters
                        val first = remember { FocusRequester() }
                        DisplayHubSettingsContent(
                            firstRowR = focus.itemRequesters(category).first(),
                            appearanceFirstR = first,
                            sidebarR = focus.categoryRequester(category),
                            scrollState = scroll,
                            isDialogOpen = false,
                            appearanceSummary = "", homeSummary = "", launcherSummary = "",
                            epgSummary = "", recordingSummary = "", onClick = {},
                            appearanceContent = { _, _ ->
                                Button(onClick = {}, modifier = Modifier.focusRequester(first)) { Text("Theme") }
                            },
                            homeContent = { _, _ -> }, launcherContent = { _, _ -> },
                            epgContent = { _, _ -> }, recordingContent = { _, _ -> },
                        )
                    },
                )
            }
        }
        fun press(title: String, key: Key) {
            compose.onNode(hasText(title) and isFocused()).performKeyInput { keyDown(key); keyUp(key) }
        }
        press(sidebarTitle, Key.DirectionRight)
        press(appearanceTitle, Key.DirectionCenter)
        press(backTitle, Key.DirectionLeft)
        press(sidebarTitle, Key.DirectionRight)
        press(backTitle, Key.DirectionDown)
        press("Theme", Key.Back)
        compose.onNodeWithText(appearanceTitle).assertIsFocused()
    }

    @Test
    fun backKeyFromContentReturnsFocusToSidebarAndBackKeyFromSidebarExitsSettings() {
        var onBackCalls = 0
        lateinit var controller: SettingNavigationController

        compose.setContent {
            KomorebiTheme {
                val destination = SettingsDestination.Default
                controller = rememberSettingNavigationController(destination)
                val sidebarRows = remember { buildSettingSidebarRows() }
                val mainScrollState = rememberScrollState()
                val sidebarScrollState = rememberScrollState()
                val scope = rememberCoroutineScope()

                SettingScaffold(
                    controller = controller,
                    destination = destination,
                    sidebarRows = sidebarRows,
                    mainScrollState = mainScrollState,
                    sidebarScrollState = sidebarScrollState,
                    onCloseDialog = { controller.closeDialog(scope) },
                    onBack = { onBackCalls++ },
                    categoryContent = { category ->
                        Button(
                            onClick = {},
                            modifier = Modifier
                                .testTag("content-${category.name}-0")
                                .focusRequester(controller.focusRequesters.itemRequesters(category)[0]),
                        ) {
                            Text(category.name)
                        }
                    },
                )
            }
        }

        compose.mainClock.advanceTimeBy(500)
        compose.waitForIdle()

        // Commit into GENERAL content pane via D-pad Center on the focused sidebar row.
        val generalSidebar = compose.onNodeWithText(org.robolectric.RuntimeEnvironment.getApplication().getString(com.beeregg2001.komorebi.R.string.appstrings_settings_category_general))
        generalSidebar.assertIsFocused()
        generalSidebar.performKeyInput {
            keyDown(Key.DirectionCenter)
            keyUp(Key.DirectionCenter)
        }
        compose.waitForIdle()
        val generalContent = compose.onNodeWithTag("content-GENERAL-0")
        generalContent.assertIsFocused()
        assertFalse(controller.isSidebarFocused)

        // Back from content returns focus to the selected sidebar row without exiting settings.
        generalContent.performKeyInput {
            keyDown(Key.Back)
            keyUp(Key.Back)
        }
        compose.waitForIdle()
        assertEquals(0, onBackCalls)
        assertTrue(controller.isSidebarFocused)
        generalSidebar.assertIsFocused()

        // Back from sidebar exits settings.
        generalSidebar.performKeyInput {
            keyDown(Key.Back)
            keyUp(Key.Back)
        }
        compose.waitForIdle()
        assertEquals(1, onBackCalls)
    }

    @Test
    fun dialogCloseViaBackHandlerRestoresItemFocusAndFallsBackToSidebarWhenUnattached() {
        lateinit var controller: SettingNavigationController
        lateinit var backDispatcher: OnBackPressedDispatcher

        compose.setContent {
            KomorebiTheme {
                val destination = SettingsDestination.Default
                controller = rememberSettingNavigationController(destination)
                val sidebarRows = remember { buildSettingSidebarRows() }
                val mainScrollState = rememberScrollState()
                val sidebarScrollState = rememberScrollState()
                val scope = rememberCoroutineScope()
                backDispatcher = LocalOnBackPressedDispatcherOwner.current!!.onBackPressedDispatcher

                SettingScaffold(
                    controller = controller,
                    destination = destination,
                    sidebarRows = sidebarRows,
                    mainScrollState = mainScrollState,
                    sidebarScrollState = sidebarScrollState,
                    onCloseDialog = { controller.closeDialog(scope) },
                    onBack = {},
                    categoryContent = { category ->
                        Button(
                            onClick = {},
                            modifier = Modifier
                                .testTag("content-${category.name}-0")
                                .focusRequester(controller.focusRequesters.itemRequesters(category)[0]),
                        ) {
                            Text(category.name)
                        }
                    },
                    dialogsContent = {
                        if (controller.activeDialog is SettingDialogState.Selection) {
                            val dialogR = remember { FocusRequester() }
                            LaunchedEffect(controller.activeDialog) {
                                dialogR.safeRequestFocus("TestSelectionDialog")
                            }
                            Box {
                                Button(
                                    onClick = {},
                                    modifier = Modifier
                                        .testTag("test-selection-dialog")
                                        .focusRequester(dialogR),
                                ) {
                                    Text("Dialog")
                                }
                            }
                        }
                    },
                )
            }
        }

        compose.mainClock.advanceTimeBy(500)
        compose.waitForIdle()

        // Focus content item, record restore target, and open dialog.
        val contentItem = compose.onNodeWithTag("content-GENERAL-0")
        contentItem.requestFocus().assertIsFocused()
        compose.runOnIdle {
            controller.recordRestoreTarget(
                controller.focusRequesters.itemRequesters(SettingsCategory.GENERAL)[0],
                SettingsCategory.GENERAL,
            )
            controller.activeDialog = SettingDialogState.Selection(
                title = "テスト",
                options = listOf("A" to "A"),
                current = "A",
                onSelect = {},
            )
        }
        compose.waitForIdle()

        // Dismiss via BackHandler and verify initial restoring state + post-600ms item focus restore.
        compose.mainClock.autoAdvance = false
        compose.runOnIdle { backDispatcher.onBackPressed() }
        assertEquals(SettingDialogState.None, controller.activeDialog)
        assertTrue(controller.isRestoringFocus)

        compose.mainClock.advanceTimeBy(600)
        compose.waitForIdle()
        assertFalse(controller.isRestoringFocus)
        contentItem.assertIsFocused()

        // Repeat with an unattached FocusRequester and verify fallback to selected sidebar category.
        compose.runOnIdle {
            controller.recordRestoreTarget(FocusRequester(), SettingsCategory.GENERAL)
            controller.activeDialog = SettingDialogState.Selection(
                title = "テスト2",
                options = listOf("A" to "A"),
                current = "A",
                onSelect = {},
            )
        }
        compose.mainClock.advanceTimeByFrame()
        compose.waitForIdle()

        compose.runOnIdle { backDispatcher.onBackPressed() }
        assertEquals(SettingDialogState.None, controller.activeDialog)
        assertTrue(controller.isRestoringFocus)

        compose.mainClock.advanceTimeBy(600)
        compose.waitForIdle()
        assertFalse(controller.isRestoringFocus)
        compose.onNodeWithText(org.robolectric.RuntimeEnvironment.getApplication().getString(com.beeregg2001.komorebi.R.string.appstrings_settings_category_general)).assertIsFocused()

        // A newly opened dialog must keep focus when the previous restore delay expires.
        compose.runOnIdle {
            controller.recordRestoreTarget(
                controller.focusRequesters.itemRequesters(SettingsCategory.GENERAL)[0],
                SettingsCategory.GENERAL,
            )
            controller.activeDialog = SettingDialogState.Selection(
                title = "First", options = listOf("A" to "A"), current = "A", onSelect = {},
            )
        }
        compose.mainClock.advanceTimeByFrame()
        compose.waitForIdle()
        compose.runOnIdle {
            backDispatcher.onBackPressed()
            controller.activeDialog = SettingDialogState.Selection(
                title = "Second", options = listOf("B" to "B"), current = "B", onSelect = {},
            )
        }
        compose.mainClock.advanceTimeBy(600)
        compose.waitForIdle()
        compose.onNodeWithTag("test-selection-dialog").assertIsFocused()
        assertFalse(controller.isRestoringFocus)
    }

    @Test
    fun settingsDestinationDeepLinks_categoryItemTourScrollAndDeviceCapabilities() {
        var caseIndex by mutableStateOf(0)
        var tourActive by mutableStateOf(false)
        lateinit var controller: SettingNavigationController
        lateinit var mainScrollState: ScrollState
        lateinit var scope: CoroutineScope

        compose.setContent {
            KomorebiTheme {
                CompositionLocalProvider(LocalUpgradeTourActive provides tourActive) {
                    key(caseIndex) {
                        val destination = when (caseIndex) {
                            0 -> SettingsDestination.Category(SettingsCategory.DEEP_TV)
                            1 -> SettingsDestination.Item(SettingsFocusTarget.COMMENT_ENGINE)
                            else -> SettingsDestination.DeviceCapabilities
                        }
                        scope = rememberCoroutineScope()
                        controller = rememberSettingNavigationController(destination)
                        mainScrollState = rememberScrollState()
                        val sidebarScrollState = rememberScrollState()

                        SettingScaffold(
                            controller = controller,
                            destination = destination,
                            sidebarRows = remember { buildSettingSidebarRows() },
                            mainScrollState = mainScrollState,
                            sidebarScrollState = sidebarScrollState,
                            onCloseDialog = { controller.closeDialog(scope) },
                            onBack = {},
                            categoryContent = { category ->
                                when (category) {
                                    SettingsCategory.COMMENT -> {
                                        Spacer(Modifier.height(1600.dp))
                                        Button(
                                            onClick = {},
                                            modifier = Modifier
                                                .testTag("comment-engine")
                                                .focusRequester(
                                                    controller.focusRequesters.focusTargetRequester(
                                                        SettingsFocusTarget.COMMENT_ENGINE,
                                                    ),
                                                ),
                                        ) {
                                            Text("Comment Engine")
                                        }
                                    }
                                    SettingsCategory.APP_INFO -> {
                                        Button(
                                            onClick = {},
                                            modifier = Modifier
                                                .testTag("device-capabilities")
                                                .focusRequester(
                                                    controller.focusRequesters.focusTargetRequester(
                                                        SettingsFocusTarget.APP_INFO_DEVICE_CAPABILITIES,
                                                    ),
                                                ),
                                        ) {
                                            Text("Device Capabilities")
                                        }
                                    }
                                    else -> {
                                        Button(
                                            onClick = {},
                                            modifier = Modifier
                                                .testTag("content-${category.name}-0")
                                                .focusRequester(
                                                    controller.focusRequesters.itemRequesters(category)[0],
                                                ),
                                        ) {
                                            Text(category.name)
                                        }
                                    }
                                }
                            },
                        )
                    }
                }
            }
        }

        // 1. SettingsDestination.Category(DEEP_TV)
        compose.mainClock.advanceTimeBy(500)
        compose.waitForIdle()
        assertEquals(SettingsCategory.DEEP_TV, controller.activeCategory)
        compose.onNodeWithText(org.robolectric.RuntimeEnvironment.getApplication().getString(com.beeregg2001.komorebi.R.string.appstrings_settings_category_deep_tv)).assertIsFocused()

        // 2. SettingsDestination.Item(COMMENT_ENGINE) during Upgrade Tour then after tour dismissal
        compose.runOnIdle {
            tourActive = true
            caseIndex = 1
        }
        compose.waitForIdle()
        compose.mainClock.advanceTimeBy(500)
        compose.waitForIdle()
        assertEquals(SettingsCategory.COMMENT, controller.activeCategory)
        assertTrue(mainScrollState.maxValue > 0)
        assertEquals(mainScrollState.maxValue, mainScrollState.value)
        compose.onNodeWithTag("comment-engine").assertIsNotFocused()

        compose.runOnIdle { tourActive = false }
        compose.waitForIdle()
        compose.mainClock.advanceTimeBy(500)
        compose.waitForIdle()
        assertFalse(controller.isSidebarFocused)
        compose.onNodeWithTag("comment-engine").assertIsFocused()

        // 3. SettingsDestination.DeviceCapabilities
        compose.runOnIdle { caseIndex = 2 }
        compose.waitForIdle()
        assertEquals(SettingsCategory.APP_INFO, controller.activeCategory)
        assertEquals(SettingDialogState.DeviceCapabilities, controller.activeDialog)

        compose.runOnIdle { controller.closeDialog(scope) }
        compose.waitForIdle()
        compose.mainClock.advanceTimeBy(600)
        compose.waitForIdle()
        assertEquals(SettingDialogState.None, controller.activeDialog)
        compose.onNodeWithTag("device-capabilities").assertIsFocused()
    }

    @Test
    fun resolveSettingContentScrollAction_unitMatrix() {
        assertEquals(
            SettingContentScrollAction.SCROLL_TO_BOTTOM_AFTER_FRAME,
            resolveSettingContentScrollAction(
                activeCategory = SettingsCategory.COMMENT,
                isUpgradeTourActive = true,
                destination = SettingsDestination.Category(SettingsCategory.COMMENT),
            ),
        )
        assertEquals(
            SettingContentScrollAction.SCROLL_TO_BOTTOM_AFTER_FRAME,
            resolveSettingContentScrollAction(
                activeCategory = SettingsCategory.COMMENT,
                isUpgradeTourActive = true,
                destination = SettingsDestination.Item(SettingsFocusTarget.COMMENT_ENGINE),
            ),
        )
        assertEquals(
            SettingContentScrollAction.SCROLL_TO_BOTTOM_AFTER_FRAME,
            resolveSettingContentScrollAction(
                activeCategory = SettingsCategory.PLAYBACK,
                isUpgradeTourActive = true,
                destination = SettingsDestination.Category(SettingsCategory.PLAYBACK),
            ),
        )
        assertEquals(
            SettingContentScrollAction.SCROLL_TO_CONNECTION_SOURCES_AFTER_FRAME,
            resolveSettingContentScrollAction(
                activeCategory = SettingsCategory.CONNECTION,
                isUpgradeTourActive = true,
                destination = SettingsDestination.Category(SettingsCategory.CONNECTION),
            ),
        )
        assertEquals(
            SettingContentScrollAction.SCROLL_TO_BOTTOM_AFTER_FRAME,
            resolveSettingContentScrollAction(
                activeCategory = SettingsCategory.DEEP_TV,
                isUpgradeTourActive = true,
                destination = SettingsDestination.Category(SettingsCategory.DEEP_TV),
            ),
        )
        assertEquals(
            SettingContentScrollAction.SCROLL_TO_TOP,
            resolveSettingContentScrollAction(
                activeCategory = SettingsCategory.PROFILE,
                isUpgradeTourActive = true,
                destination = SettingsDestination.Category(SettingsCategory.PROFILE),
            ),
        )
        assertEquals(
            SettingContentScrollAction.SCROLL_TO_TOP,
            resolveSettingContentScrollAction(
                activeCategory = SettingsCategory.GENERAL,
                isUpgradeTourActive = false,
                destination = SettingsDestination.Category(SettingsCategory.GENERAL),
            ),
        )
        assertEquals(
            SettingContentScrollAction.SCROLL_TO_TOP,
            resolveSettingContentScrollAction(
                activeCategory = SettingsCategory.GENERAL,
                isUpgradeTourActive = false,
                destination = SettingsDestination.Item(SettingsFocusTarget.COMMENT_ENGINE),
            ),
        )
        assertEquals(
            SettingContentScrollAction.NONE,
            resolveSettingContentScrollAction(
                activeCategory = SettingsCategory.COMMENT,
                isUpgradeTourActive = false,
                destination = SettingsDestination.Item(SettingsFocusTarget.COMMENT_ENGINE),
            ),
        )
        assertEquals(
            SettingContentScrollAction.SCROLL_TO_TOP,
            resolveSettingContentScrollAction(
                activeCategory = SettingsCategory.APP_INFO,
                isUpgradeTourActive = false,
                destination = SettingsDestination.DeviceCapabilities,
            ),
        )
    }

    @Test
    fun settingNavigationEffects_scrollsConnectionPastQrAndPlaybackToBottomDuringUpgradeTour() {
        var destination by mutableStateOf<SettingsDestination>(
            SettingsDestination.Category(SettingsCategory.CONNECTION),
        )
        lateinit var scrollState: androidx.compose.foundation.ScrollState

        compose.setContent {
            KomorebiTheme {
                CompositionLocalProvider(LocalUpgradeTourActive provides true) {
                    val controller = rememberSettingNavigationController(destination)
                    scrollState = rememberScrollState()
                    SettingNavigationEffects(
                        controller = controller,
                        destination = destination,
                        mainScrollState = scrollState,
                    )
                    Column(
                        modifier = Modifier
                            .size(width = 400.dp, height = 200.dp)
                            .verticalScroll(scrollState),
                    ) {
                        val contentHeight = when (controller.activeCategory) {
                            SettingsCategory.PROFILE -> 120.dp
                            else -> 900.dp
                        }
                        Box(modifier = Modifier.size(width = 400.dp, height = contentHeight))
                    }
                }
            }
        }

        compose.waitForIdle()
        assertTrue("CONNECTION should scroll past QR header (was ${scrollState.value})", scrollState.value > 0)
        assertTrue("CONNECTION should not jump to bottom (was ${scrollState.value} / ${scrollState.maxValue})", scrollState.value < scrollState.maxValue)

        // Transition to short PROFILE category (resets scroll to 0, maxValue = 0)
        compose.runOnIdle {
            destination = SettingsDestination.Category(SettingsCategory.PROFILE)
        }
        compose.waitForIdle()
        assertEquals(0, scrollState.value)

        // Transition from short PROFILE to tall PLAYBACK category: must scroll all the way to bottom!
        compose.runOnIdle {
            destination = SettingsDestination.Category(SettingsCategory.PLAYBACK)
        }
        compose.waitForIdle()
        assertTrue("PLAYBACK should have positive maxValue", scrollState.maxValue > 0)
        assertEquals(scrollState.maxValue, scrollState.value)

        // Transition to DEEP_TV category: must also scroll to bottom (Cast & Remote Volume Control)!
        compose.runOnIdle {
            destination = SettingsDestination.Category(SettingsCategory.DEEP_TV)
        }
        compose.waitForIdle()
        assertTrue("DEEP_TV should have positive maxValue", scrollState.maxValue > 0)
        assertEquals(scrollState.maxValue, scrollState.value)
    }

    @Test
    fun modalBackKeyDownAndUpDismissesOnlyDialogAndNeverTriggersOuterBackHandler() {
        var outerBackCalls = 0
        var settingsBackCalls = 0
        lateinit var controller: SettingNavigationController
        lateinit var backDispatcher: OnBackPressedDispatcher

        compose.setContent {
            KomorebiTheme {
                BackHandler(enabled = true) { outerBackCalls++ }
                val destination = SettingsDestination.Default
                controller = rememberSettingNavigationController(destination)
                val sidebarRows = remember { buildSettingSidebarRows() }
                val mainScrollState = rememberScrollState()
                val sidebarScrollState = rememberScrollState()
                val scope = rememberCoroutineScope()
                backDispatcher = LocalOnBackPressedDispatcherOwner.current!!.onBackPressedDispatcher

                SettingScaffold(
                    controller = controller,
                    destination = destination,
                    sidebarRows = sidebarRows,
                    mainScrollState = mainScrollState,
                    sidebarScrollState = sidebarScrollState,
                    onCloseDialog = { controller.closeDialog(scope) },
                    onBack = { settingsBackCalls++ },
                    categoryContent = { category ->
                        Button(
                            onClick = {},
                            modifier = Modifier
                                .testTag("content-${category.name}-0")
                                .focusRequester(controller.focusRequesters.itemRequesters(category)[0]),
                        ) {
                            Text(category.name)
                        }
                    },
                    dialogsContent = {
                        when (val dialog = controller.activeDialog) {
                            is SettingDialogState.Input -> InputDialog(
                                title = dialog.title,
                                initialValue = dialog.initialValue,
                                onDismiss = { controller.closeDialog(scope) },
                                onConfirm = { controller.closeDialog(scope) },
                            )
                            is SettingDialogState.Selection -> SelectionDialog(
                                title = dialog.title,
                                options = dialog.options,
                                current = dialog.current,
                                onDismiss = { controller.closeDialog(scope) },
                                onSelect = { controller.closeDialog(scope) },
                            )
                            else -> Unit
                        }
                    },
                )
            }
        }

        compose.mainClock.advanceTimeBy(500)
        compose.waitForIdle()

        // 1. Open InputDialog, press Key.Back -> closes only on KeyUp, never escapes to settings/home.
        compose.runOnIdle {
            controller.recordRestoreTarget(
                controller.focusRequesters.itemRequesters(SettingsCategory.GENERAL)[0],
                SettingsCategory.GENERAL,
            )
            controller.activeDialog = SettingDialogState.Input("テスト入力", "") {}
        }
        compose.waitForIdle()
        compose.mainClock.advanceTimeBy(250)
        compose.waitForIdle()

        compose.onNode(isFocused()).performKeyInput {
            keyDown(Key.Back)
            advanceEventTime(50)
            assertTrue(controller.isDialogOpen)
            keyUp(Key.Back)
        }
        compose.mainClock.advanceTimeBy(500)
        compose.waitForIdle()
        assertFalse(controller.isDialogOpen)
        assertEquals(0, settingsBackCalls)
        assertEquals(0, outerBackCalls)

        // 2. Open SelectionDialog and press Key.Back (KeyDown then KeyUp) -> closes only dialog.
        compose.runOnIdle {
            controller.activeDialog = SettingDialogState.Selection(
                title = "テスト選択",
                options = listOf("A" to "A"),
                current = "A",
                onSelect = {},
            )
        }
        compose.waitForIdle()
        compose.mainClock.advanceTimeBy(250)
        compose.waitForIdle()
        compose.onNode(isFocused()).performKeyInput {
            keyDown(Key.Back)
            advanceEventTime(50)
            assertTrue(controller.isDialogOpen)
            keyUp(Key.Back)
        }
        compose.mainClock.advanceTimeBy(500)
        compose.waitForIdle()
        assertFalse(controller.isDialogOpen)
        assertEquals(0, settingsBackCalls)
        assertEquals(0, outerBackCalls)

        // 3. Open SelectionDialog and press BackHandler directly -> closes dialog without leaking.
        compose.runOnIdle {
            controller.activeDialog = SettingDialogState.Selection(
                title = "テスト選択2",
                options = listOf("A" to "A"),
                current = "A",
                onSelect = {},
            )
        }
        compose.mainClock.advanceTimeBy(200)
        compose.waitForIdle()
        compose.runOnIdle { backDispatcher.onBackPressed() }
        compose.mainClock.advanceTimeBy(500)
        compose.waitForIdle()
        assertFalse(controller.isDialogOpen)
        assertEquals(0, settingsBackCalls)
        assertEquals(0, outerBackCalls)
    }
}
