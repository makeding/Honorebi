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
                    MobileScaffold(
                        BackendCapabilities("KONOMITV", primary = true, jellyfin = false, smb = false, honomi = false),
                        showMusicBar = false,
                        canConnectLibrary = false,
                    ) { page, _ -> Text(page.name) }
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
        compose.onNodeWithText("LIVE").assertIsDisplayed()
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
        compose.onNodeWithText("LIVE").assertIsDisplayed()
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
        action(R.string.output_start).performClick()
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
        label(R.string.mobile_my_page).performClick()
        val before = compose.onNodeWithText("MY_PAGE").fetchSemanticsNode().boundsInRoot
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
        compose.onNodeWithText("MY_PAGE").assertDoesNotExist()
        compose.runOnIdle {
            assertEdgeToEdge()
            input.press(RemoteKey.RIGHT)
            ShadowDisplayManager.removeDisplay(id)
        }
        compose.onNodeWithText("MY_PAGE").assertIsDisplayed()
        assertEquals(before, compose.onNodeWithText("MY_PAGE").fetchSemanticsNode().boundsInRoot)
        compose.runOnIdle {
            assertEdgeToEdge()
            assertNull(session.current)
            assertTrue(events.last().isCanceled)
            assertFalse(input.release(RemoteKey.RIGHT))
        }
    }

    @Test fun phonePlaybackHandsOffToExternalTvOnAttachAndRecoversOnLooseCableReconnect() {
        val sampleChannel = com.beeregg2001.komorebi.data.model.Channel(
            id = "gr011",
            displayChannelId = "gr011",
            networkId = 32736,
            serviceId = 1024,
            transportStreamId = 32736,
            remoconId = 1,
            channelNumber = "011",
            type = "GR",
            name = "NHK総合",
            jikkyoForce = 0,
            isSubchannel = false,
            isRadiochannel = false,
            isWatchable = true,
        )
        val initialSnapshot = ExternalPlaybackSnapshot(
            target = com.beeregg2001.komorebi.media.session.PlaybackTarget.Live(sampleChannel),
            positionMs = 0L,
            title = "NHK総合",
        )
        var leftPhone = false
        val unregister = session.registerPhonePlayback(
            capture = { if (leftPhone) null else initialSnapshot },
            leave = { leftPhone = true },
        )
        try {
            val id = attachDisplay()
            val output = session.begin(id, "Living Room TV")
            assertTrue(output.hasInitialHandoff)
            assertFalse(leftPhone)

            val callback = object : Window.Callback by compose.activity {}
            val input = RemoteInputDispatcher { callback }
            output.attach(input) {}
            assertTrue(leftPhone)
            assertEquals(initialSnapshot, output.handoffRequests.replayCache.lastOrNull())

            // Simulate TV playing at a new position, then cable unplugged.
            val tvSnapshot = initialSnapshot.copy(positionMs = 45_000L)
            output.setPlaybackCapture { tvSnapshot }
            session.end(output, ExternalDisplayEndReason.UNPLUGGED)
            assertEquals(tvSnapshot, session.rawPendingPhoneHandoff?.snapshot)

            // Reconnecting before dismissal hands the TV snapshot straight back to the TV.
            val reconnected = session.begin(id, "Living Room TV")
            assertTrue(reconnected.hasInitialHandoff)
            reconnected.attach(input) {}
            assertEquals(tvSnapshot, reconnected.handoffRequests.replayCache.lastOrNull())
            assertNull(session.rawPendingPhoneHandoff)

            session.end(reconnected, ExternalDisplayEndReason.MANUAL)
            assertNull(session.rawPendingPhoneHandoff)
            ShadowDisplayManager.removeDisplay(id)
        } finally {
            unregister()
            session.dismissPhoneHandoff()
        }
    }

    @Test fun unplugDelaysGentleResumeBarUntilGracePeriodElapses() {
        val sampleChannel = com.beeregg2001.komorebi.data.model.Channel(
            id = "gr011",
            displayChannelId = "gr011",
            networkId = 32736,
            serviceId = 1024,
            transportStreamId = 32736,
            remoconId = 1,
            channelNumber = "011",
            type = "GR",
            name = "NHK総合",
            jikkyoForce = 0,
            isSubchannel = false,
            isRadiochannel = false,
            isWatchable = true,
        )
        val tvSnapshot = ExternalPlaybackSnapshot(
            target = com.beeregg2001.komorebi.media.session.PlaybackTarget.Live(sampleChannel),
            positionMs = 0L,
            title = "ニュース7",
        )
        var resumed: ExternalPlaybackSnapshot? = null
        val id = attachDisplay()
        compose.setContent {
            MobileTheme(AppTheme.MONOTONE) {
                MobileDisplayHost(promptBlocked = false) {
                    val handoff = LocalExternalDisplayHandoff.current
                    MobileScaffold(
                        BackendCapabilities("KONOMITV", primary = true, jellyfin = false, smb = false, honomi = false),
                        showMusicBar = false,
                        canConnectLibrary = false,
                        castBar = handoff?.pendingPhoneHandoff?.let { pending ->
                            {
                                moe.huggy.honorebi.ui.mobile.MobileExternalHandoffResumeBar(
                                    title = pending.snapshot.title,
                                    displayName = pending.displayName,
                                    onResume = { resumed = handoff.consumePhoneHandoff() },
                                    onDismiss = handoff.dismissPhoneHandoff,
                                )
                            }
                        },
                    ) { page, _ -> Text(page.name) }
                }
            }
        }
        try {
            label(R.string.mobile_keep_touch_mode).performClick()
            val callback = object : Window.Callback by compose.activity {}
            val input = RemoteInputDispatcher { callback }
            compose.runOnIdle {
                val output = session.begin(id, "Living Room TV")
                output.setPlaybackCapture { tvSnapshot }
                output.attach(input) {}
            }
            compose.runOnIdle { ShadowDisplayManager.removeDisplay(id) }
            // Immediately after unplugging, the gentle resume bar must not flash yet.
            compose.onNodeWithText("ニュース7").assertDoesNotExist()
            // After the anti-flicker grace period, the gentle resume bar appears.
            compose.mainClock.advanceTimeBy(EXTERNAL_HANDOFF_GRACE_MS + 100L)
            compose.onNodeWithText("ニュース7").assertIsDisplayed()
            label(R.string.mobile_external_handoff_resume).performClick()
            compose.runOnIdle {
                assertEquals(tvSnapshot, resumed)
                assertNull(session.rawPendingPhoneHandoff)
            }
        } finally {
            session.dismissPhoneHandoff()
        }
    }
}
