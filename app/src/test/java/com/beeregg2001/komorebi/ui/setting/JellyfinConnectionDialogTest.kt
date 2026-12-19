package com.beeregg2001.komorebi.ui.setting

import android.app.Application
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [28], qualifiers = "w960dp-h540dp-tvdpi")
class JellyfinConnectionDialogTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun actionButtonsAndStatusStayVisibleWithoutApiTokenFieldOnTv() {
        var connectedUrl = ""
        var connectedUser = ""
        var connectedToken = "unset"
        var disconnected = false
        var dismissed = false

        compose.setContent {
            JellyfinConnectionDialog(
                initialUrl = "http://192.168.1.10:8096",
                initialUsername = "alice",
                isConnected = true,
                onDismiss = { dismissed = true },
                onConnect = { url, username, _, apiToken ->
                    connectedUrl = url
                    connectedUser = username
                    connectedToken = apiToken
                    Result.success(Unit)
                },
                onDisconnect = { disconnected = true },
                onQuickStart = { error("Quick Connect is not used by this test") },
                onQuickPoll = { false },
            )
        }

        compose.onNodeWithText("API トークン", substring = true, useUnmergedTree = true).assertDoesNotExist()
        compose.onNodeWithText("サーバー URL: http://192.168.1.10:8096", useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithText("現在の接続先: alice @ 192.168.1.10:8096", useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithTag("jellyfin-status").assertIsDisplayed()
        compose.onNodeWithText("キャンセル").assertIsDisplayed()
        compose.onNodeWithTag("jellyfin-disconnect").assertIsDisplayed()
        compose.onNodeWithTag("jellyfin-connect").assertIsDisplayed().assertIsEnabled()

        val statusBounds = compose.onNodeWithTag("jellyfin-status").getUnclippedBoundsInRoot()
        val connectBounds = compose.onNodeWithTag("jellyfin-connect").getUnclippedBoundsInRoot()
        assertTrue(statusBounds.bottom <= connectBounds.top + 1.dp)
        assertTrue(connectBounds.bottom <= 540.dp)

        compose.onNodeWithTag("jellyfin-connect").performSemanticsAction(SemanticsActions.OnClick) {
            assertEquals(true, it())
        }
        compose.waitForIdle()
        assertEquals("http://192.168.1.10:8096", connectedUrl)
        assertEquals("alice", connectedUser)
        assertEquals("", connectedToken)
        assertTrue(dismissed)
        assertEquals(false, disconnected)
    }
}
