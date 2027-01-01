package com.beeregg2001.komorebi.ui.setting

import moe.huggy.honorebi.ui.setting.ConnectionField
import android.app.Application
import androidx.activity.OnBackPressedDispatcher
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.core.app.ApplicationProvider
import com.beeregg2001.komorebi.data.ConnectionSource
import com.beeregg2001.komorebi.data.SettingsRepository
import com.beeregg2001.komorebi.ui.theme.AppTheme
import com.beeregg2001.komorebi.ui.theme.KomorebiTheme
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [28], qualifiers = "ja-rJP-w960dp-h540dp-land")
class ConnectionSettingsContentTest {
    @get:Rule val compose = createComposeRule()

    @Test fun dailyQrUsesCompactRightAlignedCloseAndRevokesOnClose() {
        val session = com.beeregg2001.komorebi.setup.ConnectionSetupSession()
        var visible by mutableStateOf(true)
        var starts = 0
        var stops = 0
        compose.setContent {
            KomorebiTheme(AppTheme.AUTUMN) {
                if (visible) ConnectionSetupDialog("接続設定", "192.168.1.10",
                    com.beeregg2001.komorebi.setup.ConnectionSetupUiState(session),
                    onStart = { starts++ }, onStop = { stops++; session.revoke() },
                    onDismiss = { visible = false }, onManualInput = {}, initialSetup = false)
            }
        }
        val close = compose.onNodeWithText("閉じる")
        close.assertIsFocused()
        compose.onNodeWithText("リモコンで手動入力").assertDoesNotExist()
        val closeBounds = close.getUnclippedBoundsInRoot()
        assertTrue("close should stay at the dialog's right edge", closeBounds.left.value > 480f)
        assertTrue("close should be compact", (closeBounds.right - closeBounds.left).value < 300f)
        assertTrue(session.accepts(session.token))
        assertEquals(1, starts); assertEquals(0, stops)
        close.performKeyInput { pressKey(Key.DirectionCenter) }
        compose.waitUntil { stops == 1 }
        compose.runOnIdle { assertFalse(session.accepts(session.token)); assertEquals(1, stops) }
    }

    @Test fun initialQrStaysOpenAfterSaveAndRevokesItsLinkWhenFinished() {
        val session = com.beeregg2001.komorebi.setup.ConnectionSetupSession()
        var finishable by mutableStateOf(false)
        var visible by mutableStateOf(true)
        var starts = 0
        var stops = 0
        compose.setContent {
            KomorebiTheme(AppTheme.AUTUMN) {
                if (visible) ConnectionSetupDialog("初期設定", "192.168.1.10",
                    com.beeregg2001.komorebi.setup.ConnectionSetupUiState(session),
                    onStart = { starts++ }, onStop = { stops++; session.revoke() },
                    onDismiss = { visible = false }, onManualInput = { visible = false },
                    initialSetup = true, canFinishInitialSetup = finishable)
            }
        }
        val finish = compose.onNodeWithText("設定を完了")
        val manual = compose.onNodeWithText("リモコンで手動入力")
        finish.assertIsNotEnabled()
        manual.assertIsFocused()
        val before = finish.getUnclippedBoundsInRoot()
        compose.runOnIdle { finishable = true }
        finish.assertIsEnabled()
        assertEquals(before, finish.getUnclippedBoundsInRoot())
        manual.assertIsFocused()
        assertTrue(session.accepts(session.token))
        assertEquals(1, starts); assertEquals(0, stops)
        finish.requestFocus().performKeyInput { pressKey(Key.DirectionCenter) }
        compose.waitUntil { stops == 1 }
        compose.runOnIdle { assertFalse(session.accepts(session.token)); assertEquals(1, stops) }
    }

    @Test fun sourceDetailsAccountAndRemoteBackPreserveOriginAndMainRowBounds() {
        val repository = SettingsRepository(ApplicationProvider.getApplicationContext())
        runBlocking {
            repository.saveString(SettingsRepository.SMB_SERVER_LIST, "[]")
            repository.saveString(SettingsRepository.BACKEND_TYPE, "")
            repository.saveString(SettingsRepository.KONOMI_IP, "")
            repository.saveString(SettingsRepository.MIRAKURUN_IP, "")
            repository.saveString(SettingsRepository.EDCB_IP, "192.168.1.20")
        }
        var back: OnBackPressedDispatcher? = null
        var selected: List<ConnectionSource> = emptyList()
        var accountClicks = 0
        var webSource: ConnectionSource? = null
        var webClicks = 0
        var entryFocus: FocusRequester? = null
        compose.setContent {
            KomorebiTheme(AppTheme.AUTUMN) {
                back = LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher
                val scroll = rememberScrollState()
                val preferences = rememberSettingPreferences(repository)
                val requesters = remember { List(ConnectionItemIndex.COUNT) { FocusRequester() } }
                entryFocus = requesters.first()
                Column(Modifier.fillMaxSize().verticalScroll(scroll)) {
                    ConnectionSettingsContent(preferences, "huggy", { accountClicks++ }, {}, false, "", {}, {}, emptyList(), {},
                        { _, _ -> }, { webSource = it; webClicks++ }, { selected = it }, {}, {}, {}, requesters,
                        remember { FocusRequester() }, scroll, false, {})
                }
            }
        }
        fun row(text: String) = compose.onNode(hasText(text) and hasClickAction() and
            if (text == "メインシステム") hasText(text) else !hasText("メインシステム"))
        compose.waitUntil { compose.onAllNodes(hasText("EDCB") and hasClickAction()).fetchSemanticsNodes().size == 2 }
        // The settings guide and sidebar both enter via the first requester.
        compose.runOnIdle { entryFocus!!.requestFocus() }
        val topPhoneSetup = compose.onNode(
            hasText("スマホで設定") and hasClickAction() and
                SemanticsMatcher("top bounds") { it.boundsInRoot.top in 1f..300f },
        )
        topPhoneSetup.assertIsFocused().performKeyInput { pressKey(Key.DirectionDown) }
        row("KonomiTV").assertIsFocused().performKeyInput { pressKey(Key.DirectionUp) }
        topPhoneSetup.assertIsFocused().performKeyInput { pressKey(Key.DirectionCenter) }
        assertEquals(1, webClicks)
        assertNull(webSource)
        row("メインシステム").assertIsEnabled()
        val mainBounds = row("メインシステム").getUnclippedBoundsInRoot()
        row("Mirakurun").requestFocus().performKeyInput { pressKey(Key.DirectionDown) }
        row("Jellyfin").assertIsFocused().performKeyInput { pressKey(Key.DirectionDown) }
        row("新しいSMBサーバーを追加").assertIsFocused().performKeyInput { pressKey(Key.DirectionDown) }
        row("メインシステム").assertIsFocused().performKeyInput { pressKey(Key.DirectionDown) }
        row("優先ソース").assertIsFocused()
        row("KonomiTV").requestFocus().performKeyInput { pressKey(Key.DirectionCenter) }
        row("スマホで設定").assertIsFocused().performKeyInput { pressKey(Key.DirectionCenter) }
        assertEquals(ConnectionSource.KONOMITV, webSource)
        row("ログアウト").performScrollTo().requestFocus().performKeyInput { pressKey(Key.DirectionCenter) }
        assertEquals(1, accountClicks)
        compose.runOnIdle { back!!.onBackPressed() }
        row("KonomiTV").assertIsFocused()
        compose.onAllNodesWithText("HonomiTV アカウント").assertCountEquals(0)
        assertEquals(mainBounds, row("メインシステム").getUnclippedBoundsInRoot())
        row("EDCB").requestFocus().performKeyInput { pressKey(Key.DirectionCenter) }
        row("HTTP/HTTPSポート").assertExists()
        row("録画ファイルの再生方式").assertExists()
        compose.runOnIdle { back!!.onBackPressed() }
        row("EDCB").assertIsFocused().performKeyInput { pressKey(Key.DirectionDown) }
        row("EPGStation").assertIsFocused().performKeyInput { pressKey(Key.DirectionCenter) }
        row("スマホで設定").assertIsFocused().performKeyInput { pressKey(Key.DirectionCenter) }
        assertEquals(ConnectionSource.EPGSTATION, webSource)
        row("8888").assertExists()
        compose.runOnIdle { back!!.onBackPressed() }
        row("EPGStation").assertIsFocused().performKeyInput { pressKey(Key.DirectionDown) }
        row("Mirakurun").assertIsFocused()
        compose.onNodeWithText("192.168.1.20:4510").assertExists()
        runBlocking { repository.saveString(SettingsRepository.KONOMI_IP, "https://tv.example.org") }
        compose.waitUntil { row("メインシステム").fetchSemanticsNode().config.contains(androidx.compose.ui.semantics.SemanticsProperties.Disabled).not() }
        compose.onNodeWithText("huggy @ tv.example.org:7000").assertExists()
        assertEquals(mainBounds, row("メインシステム").getUnclippedBoundsInRoot())
        row("メインシステム").requestFocus().performKeyInput { pressKey(Key.DirectionCenter) }
        assertEquals(listOf(ConnectionSource.KONOMITV, ConnectionSource.EDCB, ConnectionSource.TIF), selected)
        runBlocking { repository.saveString(SettingsRepository.BACKEND_TYPE, "TIF") }
        compose.waitUntil {
            compose.onAllNodesWithText("TV入力を再読み込み").fetchSemanticsNodes().isNotEmpty()
        }
        row("メインシステム").requestFocus().performKeyInput { pressKey(Key.DirectionDown) }
        compose.onNodeWithText("チャンネル診断").assertIsFocused()
            .performKeyInput { pressKey(Key.DirectionDown) }
        compose.onNodeWithText("TV入力を再読み込み").assertIsFocused()
            .performKeyInput { pressKey(Key.DirectionDown) }
        row("優先ソース").assertIsFocused().performKeyInput { pressKey(Key.DirectionUp) }
        compose.onNodeWithText("TV入力を再読み込み").assertIsFocused()
            .performKeyInput { pressKey(Key.DirectionUp) }
        compose.onNodeWithText("チャンネル診断").assertIsFocused()
    }

    @Test fun jellyfinSectionShowsStatusAndPreservesDpadChain() {
        val repository = SettingsRepository(ApplicationProvider.getApplicationContext())
        runBlocking {
            repository.clearJellyfinCredentials()
            repository.saveString(SettingsRepository.SMB_SERVER_LIST, "[]")
        }
        var jellyfinClicks = 0
        var jellyfinLogoutClicks = 0
        var editedField: ConnectionField? = null
        var hasMultipleProfiles by mutableStateOf(false)
        compose.setContent {
            KomorebiTheme(AppTheme.AUTUMN) {
                val scroll = rememberScrollState()
                val preferences = rememberSettingPreferences(repository)
                val requesters = remember { List(ConnectionItemIndex.COUNT) { FocusRequester() } }
                Column(Modifier.fillMaxSize().verticalScroll(scroll)) {
                    ConnectionSettingsContent(
                        preferences, "huggy", {}, {}, false, "", {}, {}, emptyList(), {},
                        { field, _ -> editedField = field }, {}, {}, {}, {}, {}, requesters,
                        remember { FocusRequester() }, scroll, false, {},
                        hasMultipleProfiles = hasMultipleProfiles,
                        onEditJellyfin = { jellyfinClicks++ },
                        onLogoutJellyfin = { jellyfinLogoutClicks++ },
                    )
                }
            }
        }
        val jellyfinRow = compose.onNode(hasText("Jellyfin") and hasClickAction())
        val addSmbRow = compose.onNode(hasText("新しいSMBサーバーを追加") and hasClickAction())
        jellyfinRow.performScrollTo().assertIsDisplayed()
        jellyfinRow.requestFocus().performKeyInput { pressKey(Key.DirectionDown) }
        addSmbRow.assertIsFocused().performKeyInput { pressKey(Key.DirectionDown) }
        compose.onNode(hasText("メインシステム") and hasClickAction()).assertIsFocused()
            .performKeyInput { pressKey(Key.DirectionUp) }
        addSmbRow.assertIsFocused().performKeyInput { pressKey(Key.DirectionUp) }
        jellyfinRow.assertIsFocused()
        jellyfinRow.performKeyInput { pressKey(Key.DirectionUp) }
        compose.onNode(hasText("Mirakurun") and hasClickAction()).assertIsFocused()

        val tlsLabel = androidx.test.core.app.ApplicationProvider
            .getApplicationContext<android.app.Application>()
            .getString(com.beeregg2001.komorebi.R.string.setting_text_9333a38bb0cd)
        val headersRow = compose.onNode(hasText("HTTP ヘッダー設定") and hasClickAction())
        headersRow.performScrollTo().requestFocus()
            .performKeyInput { pressKey(Key.DirectionDown) }
        compose.onNode(hasText(tlsLabel) and hasClickAction()).assertIsFocused()
            .performKeyInput { pressKey(Key.DirectionDown) }
        compose.onNode(hasText(tlsLabel) and hasClickAction()).assertIsFocused()
            .performKeyInput { pressKey(Key.DirectionUp) }
        headersRow.assertIsFocused()

        // Single-user mode: 接続先モード is hidden and スマホで設定 <-> サーバーを検索 chain is preserved
        jellyfinRow.performScrollTo().requestFocus().performKeyInput { pressKey(Key.DirectionCenter) }
        compose.onNodeWithText("Jellyfin 設定").assertIsDisplayed()
        compose.onNode(hasText("接続先モード") and hasClickAction()).assertDoesNotExist()
        compose.onNode(hasText("スマホで設定") and hasClickAction()).assertIsFocused()
            .performKeyInput { pressKey(Key.DirectionDown) }
        compose.onNode(hasText("サーバーを検索") and hasClickAction()).assertIsFocused()
            .performKeyInput { pressKey(Key.DirectionUp) }
        compose.onNode(hasText("スマホで設定") and hasClickAction()).assertIsFocused()

        // Multi-profile mode: 接続先モード appears and sits in スマホで設定 <-> 接続先モード <-> サーバーを検索
        compose.runOnIdle { hasMultipleProfiles = true }
        compose.onNode(hasText("スマホで設定") and hasClickAction()).assertIsFocused()
            .performKeyInput { pressKey(Key.DirectionDown) }
        compose.onNode(hasText("接続先モード") and hasClickAction()).assertIsFocused()
            .performKeyInput { pressKey(Key.DirectionDown) }
        compose.onNode(hasText("サーバーを検索") and hasClickAction()).assertIsFocused()
            .performKeyInput { pressKey(Key.DirectionDown) }
        compose.onNode(hasText("サーバー URL") and hasClickAction()).assertIsFocused()
            .performKeyInput { pressKey(Key.DirectionCenter) }
        assertEquals(ConnectionField.JELLYFIN_URL, editedField)

        compose.onNode(hasText("サーバー URL") and hasClickAction())
            .performKeyInput { pressKey(Key.DirectionDown) }
        compose.onNode(hasText("ログイン") and hasClickAction()).assertIsFocused()
            .performKeyInput { pressKey(Key.DirectionCenter) }
        assertEquals(1, jellyfinClicks)

        // Saving URL only shows 未ログイン on root, and logging in shows alice @ jf.example.com + ログアウト
        runBlocking {
            repository.saveJellyfinUrl("https://jf.example.com")
        }
        compose.waitUntil {
            compose.onAllNodesWithText("ユーザー名とパスワードでログイン").fetchSemanticsNodes().isNotEmpty()
        }

        runBlocking {
            repository.saveJellyfinCredentials(
                url = "https://jf.example.com",
                username = "alice",
                userId = "u1",
                accessToken = "tok-1",
            )
        }
        compose.waitUntil {
            compose.onAllNodesWithText("ログアウト").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNode(hasText("ログアウト") and hasClickAction()).requestFocus()
            .performKeyInput { pressKey(Key.DirectionCenter) }
        assertEquals(1, jellyfinLogoutClicks)

        compose.onNode(hasText("接続設定に戻る") and hasClickAction()).requestFocus()
            .performKeyInput { pressKey(Key.DirectionCenter) }
        compose.waitUntil {
            compose.onAllNodesWithText("alice @ jf.example.com").fetchSemanticsNodes().isNotEmpty()
        }
        jellyfinRow.assertIsFocused()
    }
}
