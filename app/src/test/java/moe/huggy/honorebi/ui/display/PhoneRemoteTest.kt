package moe.huggy.honorebi.ui.display

import android.app.Application
import android.view.KeyEvent
import android.view.Window
import androidx.activity.ComponentActivity
import androidx.compose.material3.Surface
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import com.beeregg2001.komorebi.R
import com.beeregg2001.komorebi.ui.theme.AppTheme
import moe.huggy.honorebi.ui.input.RemoteInputDispatcher
import moe.huggy.honorebi.ui.input.RemoteKey
import moe.huggy.honorebi.ui.mobile.MobileTheme
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34], qualifiers = "en-rUS-w390dp-h800dp-port-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PhoneRemoteTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private val keys = mutableListOf<KeyEvent>()
    private var disconnected = false

    private fun showRemote() {
        val callback = object : Window.Callback by compose.activity {
            override fun dispatchKeyEvent(event: KeyEvent) = keys.add(event)
        }
        val input = RemoteInputDispatcher { callback }
        compose.setContent {
            MobileTheme(AppTheme.MONOTONE) {
                Surface { PhoneRemote("Studio Display", input) { disconnected = true } }
            }
        }
    }

    private fun button(id: Int) = compose.onNodeWithContentDescription(compose.activity.getString(id))
    private fun label(id: Int) = compose.onNodeWithText(compose.activity.getString(id))

    @Test fun dpadDeliversPairedPressesAndSystemBackGoesToTv() {
        showRemote()
        compose.onRoot().captureToImage().asAndroidBitmap().let { image ->
            java.io.File("build/remote-portrait.png").outputStream().use { image.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
        }
        button(R.string.output_up).assertIsDisplayed().performTouchInput { click() }
        button(R.string.epg_confirm).performTouchInput { click() }
        button(R.string.output_play_pause).assertIsDisplayed().performClick()
        compose.runOnIdle { compose.activity.onBackPressedDispatcher.onBackPressed() }
        assertEquals(listOf(RemoteKey.UP, RemoteKey.CONFIRM, RemoteKey.PLAY_PAUSE, RemoteKey.BACK)
            .flatMap { listOf(it.code, it.code) }, keys.map { it.keyCode })
        assertTrue(keys.chunked(2).all { (down, up) ->
            down.action == KeyEvent.ACTION_DOWN && up.action == KeyEvent.ACTION_UP && down.downTime == up.downTime
        })
        assertFalse(disconnected)
        label(R.string.output_disconnect).performClick()
        compose.runOnIdle { assertTrue(disconnected) }
    }

    @Test
    @Config(qualifiers = "en-rUS-w780dp-h360dp-land-mdpi")
    fun landscapeTouchpadStepsWithoutConfirmingSwipesAndCanSwitchBack() {
        showRemote()
        label(R.string.output_touchpad).assertIsDisplayed().performClick()
        val pad = label(R.string.output_touch_hint).assertIsDisplayed()
        compose.onRoot().captureToImage().asAndroidBitmap().let { image ->
            java.io.File("build/remote-landscape.png").outputStream().use { image.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
        }
        pad.performTouchInput { swipeRight() }
        compose.runOnIdle {
            assertTrue(keys.isNotEmpty())
            assertTrue(keys.all { it.keyCode == KeyEvent.KEYCODE_DPAD_RIGHT })
            keys.clear()
        }
        pad.performTouchInput { click() }
        compose.runOnIdle { assertEquals(listOf(0, 1), keys.map { it.action }) }
        label(R.string.output_dpad).performClick()
        button(R.string.output_down).assertIsDisplayed()
        button(R.string.video_fast_forward).assertIsDisplayed()
    }
}
