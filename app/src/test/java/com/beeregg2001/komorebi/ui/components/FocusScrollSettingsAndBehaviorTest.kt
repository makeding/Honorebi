package com.beeregg2001.komorebi.ui.components

import android.app.Application
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.beeregg2001.komorebi.common.UiSoundEffectMode
import com.beeregg2001.komorebi.data.FocusScrollMode
import com.beeregg2001.komorebi.data.SettingsRepository
import com.beeregg2001.komorebi.ui.setting.HomeEnvironment
import com.beeregg2001.komorebi.ui.setting.LauncherSettingsContent
import com.beeregg2001.komorebi.ui.theme.KomorebiTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [28], qualifiers = "ja-rJP-w960dp-h540dp-land-mdpi")
class FocusScrollSettingsAndBehaviorTest {

    @get:Rule
    val compose = createComposeRule()

    @Before
    fun grantManifestReceiverPermission() {
        val context = RuntimeEnvironment.getApplication()
        Shadows.shadowOf(context).grantPermissions(
            "${context.packageName}.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION",
        )
    }

    @Test
    fun repositoryPersistsAndFallsBackFocusScrollMode() {
        val repository = SettingsRepository(ApplicationProvider.getApplicationContext<Application>())
        runBlocking {
            repository.saveString(SettingsRepository.FOCUS_SCROLL_MODE, "INVALID_VALUE")
            assertEquals(FocusScrollMode.SAFE_MARGIN, repository.focusScrollMode.first())

            repository.saveString(
                SettingsRepository.FOCUS_SCROLL_MODE,
                FocusScrollMode.HYBRID_PIVOT.name,
            )
            assertEquals(FocusScrollMode.HYBRID_PIVOT, repository.focusScrollMode.first())

            repository.saveString(
                SettingsRepository.FOCUS_SCROLL_MODE,
                FocusScrollMode.SYSTEM_DEFAULT.name,
            )
            assertEquals(FocusScrollMode.SYSTEM_DEFAULT, repository.focusScrollMode.first())
        }
    }

    @Test
    fun launcherSettingsDisplaysFocusScrollItemAndSupportsDpadNavigation() {
        var editedCount = 0
        lateinit var soundRequester: FocusRequester

        compose.setContent {
            KomorebiTheme {
                val itemRs = remember { List(6) { FocusRequester() } }
                soundRequester = itemRs[4]
                val sidebarR = remember { FocusRequester() }
                Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                    LauncherSettingsContent(
                        showAppsTab = true,
                        appColumns = "AUTO",
                        showAppLabels = true,
                        uiSoundEffectsMode = UiSoundEffectMode.OFF,
                        focusScrollMode = FocusScrollMode.HYBRID_PIVOT,
                        environment = HomeEnvironment.ANDROID_TV,
                        isDefaultHome = false,
                        itemRs = itemRs,
                        sidebarR = sidebarR,
                        onToggleAppsTab = {},
                        onEditColumns = {},
                        onToggleAppLabels = {},
                        onEditUiSoundEffectsMode = {},
                        onEditFocusScrollMode = { editedCount++ },
                        onOpenDefaultHomeGuide = {},
                        onClick = {},
                    )
                }
            }
        }

        compose.runOnIdle { soundRequester.requestFocus() }
        compose.onNode(hasText("UI マイクロ効果音")).assertIsFocused()
        compose.onNode(hasText("UI マイクロ効果音")).performKeyInput { pressKey(Key.DirectionDown) }
        compose.onNode(hasText("フォーカス移動時のスクロール")).assertIsFocused()
        compose.onNode(hasText(FocusScrollMode.HYBRID_PIVOT.label)).assertExists()
        compose.onNode(hasText("フォーカス移動時のスクロール"))
            .performKeyInput { pressKey(Key.DirectionCenter) }
        compose.waitForIdle()
        assertEquals(1, editedCount)
    }

    @Test
    fun safeMarginDoesNotScrollWhenMovingFromHeaderToQuickApps() {
        val offset = measureScrollOffsetFromHeaderToQuickApps(FocusScrollMode.SAFE_MARGIN)
        assertEquals(0, offset)
    }

    @Test
    fun hybridPivotDoesNotScrollWhenMovingFromHeaderToQuickApps() {
        val offset = measureScrollOffsetFromHeaderToQuickApps(FocusScrollMode.HYBRID_PIVOT)
        assertEquals(0, offset)
    }

    @Test
    fun systemDefaultScrollsUnderTvPivotWhenMovingFromHeaderToQuickApps() {
        val offset = measureScrollOffsetFromHeaderToQuickApps(FocusScrollMode.SYSTEM_DEFAULT)
        assertTrue("Expected TV pivot scroll for SYSTEM_DEFAULT, got $offset", offset > 0)
    }

    @OptIn(ExperimentalFoundationApi::class)
    private fun measureScrollOffsetFromHeaderToQuickApps(mode: FocusScrollMode): Int {
        val tvPivot30Spec = object : BringIntoViewSpec {
            override fun calculateScrollDistance(
                offset: Float,
                size: Float,
                containerSize: Float,
            ): Float = offset - (containerSize * 0.3f)
        }

        lateinit var listState: LazyListState
        lateinit var heroRequester: FocusRequester
        lateinit var appsRequester: FocusRequester

        compose.setContent {
            listState = rememberLazyListState()
            heroRequester = remember { FocusRequester() }
            appsRequester = remember { FocusRequester() }
            CompositionLocalProvider(
                LocalBringIntoViewSpec provides tvPivot30Spec,
                LocalFocusScrollMode provides mode,
            ) {
                ProvideVerticalFocusScrollSpec(
                    isAtTop = {
                        listState.firstVisibleItemIndex == 0 &&
                            listState.firstVisibleItemScrollOffset == 0
                    },
                    topSafeInset = 76.dp,
                    bottomSafeInset = 64.dp,
                ) {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(top = 76.dp, bottom = 56.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        item {
                            Box(
                                Modifier
                                    .fillMaxWidth()
                                    .height(168.dp)
                                    .focusRequester(heroRequester)
                                    .focusable(),
                            )
                        }
                        item {
                            Box(
                                Modifier
                                    .fillMaxWidth()
                                    .height(46.dp)
                                    .focusRequester(appsRequester)
                                    .focusable(),
                            )
                        }
                        item {
                            Box(
                                Modifier
                                    .fillMaxWidth()
                                    .height(220.dp)
                                    .focusable(),
                            )
                        }
                    }
                }
            }
        }

        compose.runOnIdle { heroRequester.requestFocus() }
        compose.waitForIdle()
        compose.runOnIdle { appsRequester.requestFocus() }
        compose.waitForIdle()

        return compose.runOnIdle { listState.firstVisibleItemScrollOffset }
    }
}
