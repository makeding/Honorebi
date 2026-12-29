package moe.huggy.honorebi.ui.display

import android.app.Application
import android.content.pm.PackageManager
import android.hardware.display.DisplayManager
import android.view.Display
import android.view.KeyEvent
import android.view.View
import android.view.Window
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.compose.material3.Text
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import com.beeregg2001.komorebi.R
import com.beeregg2001.komorebi.ui.theme.AppTheme
import moe.huggy.honorebi.ui.input.RemoteInputDispatcher
import moe.huggy.honorebi.ui.input.RemoteKey
import moe.huggy.honorebi.data.BackendCapabilities
import moe.huggy.honorebi.ui.mobile.MobileScaffold
import moe.huggy.honorebi.ui.mobile.MobileTheme
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDisplayManager

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [29], qualifiers = "en-rUS-w390dp-h800dp-port-mdpi")
class MobileDisplayHostTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private val session = ExternalDisplaySession

    private fun attachDisplay(): Int {
        val id = ShadowDisplayManager.addDisplay("w1280dp-h720dp-land", 2)
        val display = compose.activity.getSystemService(DisplayManager::class.java).getDisplay(id)
        shadowOf(display).setFlags(Display.FLAG_PRESENTATION)
        return id
    }

    private fun showMobile() {
        compose.setContent {
            MobileTheme(AppTheme.MONOTONE) {
                MobileDisplayHost(promptBlocked = false) {
                    MobileScaffold(BackendCapabilities("KONOMITV", primary = true, jellyfin = false,
                        smb = false, honomi = false)) { page, _ -> Text(page.name) }
                }
            }
        }
    }

    private fun label(id: Int) = compose.onNodeWithText(compose.activity.getString(id))
    private fun action(id: Int) = compose.onNodeWithContentDescription(compose.activity.getString(id))

    @Test
    @Config(sdk = [24, 25])
    fun androidSevenKeepsMobileUiEvenWithAnExternalDisplay() {
        val id = attachDisplay()
        showMobile()
        compose.onNodeWithText("HOME").assertIsDisplayed()
        action(R.string.output_start).assertDoesNotExist()
        compose.runOnIdle { ShadowDisplayManager.removeDisplay(id) }
    }

    @Test
    @Config(sdk = [26, 28])
    fun legacyFreeformUsesTheExternalBoundsWithoutNewerWindowApis() {
        val id = attachDisplay()
        val activity = compose.activity
        shadowOf(activity.packageManager).setSystemFeature(PackageManager.FEATURE_FREEFORM_WINDOW_MANAGEMENT, true)
        val display = activity.getSystemService(DisplayManager::class.java).getDisplay(id)
        val options = activity.tvLaunchOptions(display)
        assertEquals(id, options.launchDisplayId)
        assertEquals(android.graphics.Rect(0, 0, 1280, 720), options.launchBounds)
        showMobile()
        label(R.string.mobile_keep_touch_mode).performClick()
        compose.runOnIdle { session.begin(id, "Legacy HDMI") }
        compose.onNodeWithText("Legacy HDMI").assertIsDisplayed()
        compose.runOnIdle { ShadowDisplayManager.removeDisplay(id) }
        compose.onNodeWithText("HOME").assertIsDisplayed()
    }

    @Test fun hotplugAsksOnceAndRejectionKeepsManualNavigationAvailable() {
        shadowOf(compose.activity.packageManager).setSystemFeature(
            PackageManager.FEATURE_ACTIVITIES_ON_SECONDARY_DISPLAYS, false,
        )
        showMobile()
        action(R.string.output_start).assertDoesNotExist()
        val id = compose.runOnIdle { attachDisplay() }
        label(R.string.mobile_keep_touch_mode).performClick()
        label(R.string.mobile_keep_touch_mode).assertDoesNotExist()
        action(R.string.appstrings_settings_title).performClick()
        label(R.string.output_start).performClick()
        label(R.string.output_failure_details).assertIsDisplayed()
        label(R.string.mobile_keep_touch_mode).performClick()
        compose.runOnIdle {
            assertNull(session.current)
            ShadowDisplayManager.removeDisplay(id)
        }
        action(R.string.output_start).assertDoesNotExist()
        val next = compose.runOnIdle { attachDisplay() }
        label(R.string.mobile_keep_touch_mode).assertIsDisplayed()
        compose.runOnIdle { ShadowDisplayManager.removeDisplay(next) }
    }

    @Suppress("DEPRECATION")
    @Test fun unplugCancelsHeldInputAndRestoresTheMobileDestination() {
        val id = attachDisplay()
        val window = compose.activity.window
        compose.runOnUiThread {
            val transparent = SystemBarStyle.auto(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT)
            compose.activity.enableEdgeToEdge(statusBarStyle = transparent, navigationBarStyle = transparent)
        }
        showMobile()
        label(R.string.mobile_keep_touch_mode).performClick()
        action(R.string.appstrings_settings_title).performClick()
        label(R.string.appstrings_settings_title).performClick()
        val before = compose.onNodeWithText("SETTINGS").fetchSemanticsNode().boundsInRoot
        val layoutFlags = View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
        fun assertEdgeToEdge() {
            assertEquals(layoutFlags, window.decorView.systemUiVisibility and layoutFlags)
            assertEquals(android.graphics.Color.TRANSPARENT, window.statusBarColor)
            assertEquals(android.graphics.Color.TRANSPARENT, window.navigationBarColor)
        }
        val events = mutableListOf<KeyEvent>()
        val callback = object : Window.Callback by compose.activity {
            override fun dispatchKeyEvent(event: KeyEvent) = events.add(event)
        }
        val input = RemoteInputDispatcher { callback }
        compose.runOnIdle {
            assertEdgeToEdge()
            session.begin(id, "Studio Display").attach(input) {}
        }
        compose.onNodeWithText("Studio Display").assertIsDisplayed()
        compose.onNodeWithText("SETTINGS").assertDoesNotExist()
        compose.runOnIdle {
            assertEdgeToEdge()
            input.press(RemoteKey.RIGHT)
            ShadowDisplayManager.removeDisplay(id)
        }
        compose.onNodeWithText("SETTINGS").assertIsDisplayed()
        assertEquals(before, compose.onNodeWithText("SETTINGS").fetchSemanticsNode().boundsInRoot)
        compose.runOnIdle {
            assertEdgeToEdge()
            assertNull(session.current)
            assertTrue(events.last().isCanceled)
            assertFalse(input.release(RemoteKey.RIGHT))
        }
    }
}
