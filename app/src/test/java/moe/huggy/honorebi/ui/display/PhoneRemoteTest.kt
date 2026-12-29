package moe.huggy.honorebi.ui.display

import android.app.Application
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.view.KeyEvent
import android.view.Window
import androidx.activity.ComponentActivity
import androidx.compose.material3.Surface
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import com.beeregg2001.komorebi.R
import com.beeregg2001.komorebi.ui.theme.AppTheme
import moe.huggy.honorebi.ui.input.RemoteInputDispatcher
import moe.huggy.honorebi.ui.input.RemoteKey
import moe.huggy.honorebi.ui.mobile.MobileTheme
import moe.huggy.honorebi.media.ApplyPlaybackAudioOutput
import moe.huggy.honorebi.media.LocalPlaybackAudioOutput
import moe.huggy.honorebi.media.PlaybackAudioOutput
import androidx.media3.exoplayer.ExoPlayer
import java.lang.reflect.Proxy
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.AudioDeviceInfoBuilder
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
    private val audio = PlaybackAudioOutput()
    private var disconnected = false

    private fun showRemote() {
        val callback = object : Window.Callback by compose.activity {
            override fun dispatchKeyEvent(event: KeyEvent) = keys.add(event)
        }
        val input = RemoteInputDispatcher { callback }
        compose.setContent {
            MobileTheme(AppTheme.MONOTONE) {
                Surface { PhoneRemote("Studio Display", input, audio) { disconnected = true } }
            }
        }
    }

    private fun button(id: Int) = compose.onNodeWithContentDescription(compose.activity.getString(id))
    private fun label(id: Int) = compose.onNodeWithText(compose.activity.getString(id))

    @Test fun blankPhoneWakesOnOneTapWithoutSendingInputToTheTv() {
        val window = compose.activity.window
        compose.runOnUiThread {
            window.attributes = window.attributes.apply { screenBrightness = 0.65f }
        }
        showRemote()
        compose.mainClock.advanceTimeBy(10_000)
        label(R.string.output_touchpad).performTouchInput { click() }
        compose.mainClock.advanceTimeBy(10_000)
        label(R.string.output_touch_hint).assertIsDisplayed()
        compose.mainClock.advanceTimeBy(5_100)
        val screen = button(R.string.output_wake_phone).assertIsDisplayed()
        val pixels = screen.captureToImage().toPixelMap()
        assertEquals(Color.Black, pixels[pixels.width / 2, pixels.height / 2])
        compose.runOnIdle { assertEquals(0f, window.attributes.screenBrightness, 0f) }
        screen.performTouchInput { click() }
        label(R.string.output_touch_hint).assertIsDisplayed()
        compose.runOnIdle {
            assertEquals(0.65f, window.attributes.screenBrightness, 0f)
            assertTrue(keys.isEmpty())
        }
        compose.mainClock.advanceTimeBy(15_100)
        button(R.string.output_wake_phone).assertIsDisplayed()
        compose.runOnIdle { compose.activity.onBackPressedDispatcher.onBackPressed() }
        label(R.string.output_touch_hint).assertIsDisplayed()
        assertTrue(keys.isEmpty())
    }

    @Test fun holdingDirectionAndChoosingAudioSuspendTheIdleTimer() {
        showRemote()
        val up = button(R.string.output_up)
        up.performTouchInput { down(center) }
        compose.mainClock.advanceTimeBy(16_000)
        up.assertIsDisplayed().performTouchInput { up() }
        assertEquals(KeyEvent.ACTION_UP, keys.last().action)
        assertFalse(keys.last().isCanceled)
        button(R.string.output_audio).performClick()
        compose.mainClock.advanceTimeBy(16_000)
        label(R.string.output_audio_default).assertIsDisplayed().performClick()
        compose.mainClock.advanceTimeBy(10_000)
        up.assertIsDisplayed()
        compose.mainClock.advanceTimeBy(5_100)
        button(R.string.output_wake_phone).assertIsDisplayed()
    }

    @Test fun audioChoiceReachesPlayerAndRemovalRestoresSystemRouting() {
        val speaker = AudioDeviceInfoBuilder.newBuilder().setType(AudioDeviceInfo.TYPE_BUILTIN_SPEAKER).build()
        val manager = shadowOf(compose.activity.getSystemService(AudioManager::class.java))
        manager.setOutputDevices(listOf(speaker))
        val routes = mutableListOf<AudioDeviceInfo?>()
        val player = Proxy.newProxyInstance(ExoPlayer::class.java.classLoader, arrayOf(ExoPlayer::class.java)) { proxy, method, args ->
            when (method.name) {
                "setPreferredAudioDevice" -> { routes.add(args!![0] as AudioDeviceInfo?); null }
                "equals" -> proxy === args!![0]
                "hashCode" -> System.identityHashCode(proxy)
                "toString" -> "ExternalPlayer"
                else -> error(method.name)
            }
        } as ExoPlayer
        compose.setContent {
            MobileTheme(AppTheme.MONOTONE) {
                PhoneRemote("Studio Display", null, audio) {}
                CompositionLocalProvider(LocalPlaybackAudioOutput provides audio) {
                    ApplyPlaybackAudioOutput(player)
                }
            }
        }
        button(R.string.output_audio).performClick()
        label(R.string.output_audio_phone).performClick()
        compose.runOnIdle {
            assertSame(speaker, routes.last())
            manager.removeOutputDevice(speaker, true)
        }
        compose.runOnIdle { assertEquals(listOf(null, speaker, null), routes) }
    }

    @Test fun dpadDeliversPairedPressesAndSystemBackGoesToTv() {
        showRemote()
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
