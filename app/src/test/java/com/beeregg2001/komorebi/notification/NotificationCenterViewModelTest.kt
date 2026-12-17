package com.beeregg2001.komorebi.notification

import android.app.Notification
import android.content.Context
import android.os.UserHandle
import android.service.notification.StatusBarNotification
import androidx.test.core.app.ApplicationProvider
import com.beeregg2001.komorebi.data.SettingsRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class NotificationCenterViewModelTest {

    private val mainDispatcher = UnconfinedTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(mainDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun ongoingBadgeClearsAfterFirstOpenPersistsAcrossRecreateAndReturnsOnContentChange() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val settings = SettingsRepository(context)
        settings.setNotificationOngoingCollapsed(false)
        settings.saveNotificationSeenOngoingSignatures(emptyMap())
        val repo = NotificationCenterRepository(context)
        val vm = NotificationCenterViewModel(repo, settings)
        val collectorJob = launch { vm.uiState.collect { } }

        repo.onNotificationsChanged(
            arrayOf(ongoingSbn(context, title = "VPN", text = "Connected")),
        )

        val beforeOpen = withTimeout(5_000L) {
            vm.uiState.first { it.isOngoingStateLoaded && it.notifications.size == 1 }
        }
        assertEquals(1, beforeOpen.badgeNotificationCount)
        assertFalse(beforeOpen.isOngoingCollapsed)

        // First open marks ongoing notifications as seen -> badge clears
        vm.markOngoingNotificationsSeen()
        val afterOpen = withTimeout(5_000L) {
            vm.uiState.first { it.badgeNotificationCount == 0 }
        }
        assertEquals(0, afterOpen.badgeNotificationCount)

        // Collapse ongoing notifications inside the app
        vm.toggleOngoingNotificationsCollapsed()
        val collapsed = withTimeout(5_000L) {
            vm.uiState.first { it.isOngoingCollapsed }
        }
        assertTrue(collapsed.isOngoingCollapsed)
        withTimeout(5_000L) {
            settings.notificationOngoingCollapsed.first { it }
            settings.notificationSeenOngoingSignatures.first { it.isNotEmpty() }
        }
        collectorJob.cancel()

        // Recreate ViewModel (simulating app restart) with identical ongoing content
        val repo2 = NotificationCenterRepository(context)
        repo2.onNotificationsChanged(
            arrayOf(ongoingSbn(context, title = "VPN", text = "Connected", postTimeMs = 2_000_000L)),
        )
        val vm2 = NotificationCenterViewModel(repo2, SettingsRepository(context))
        val collectorJob2 = launch { vm2.uiState.collect { } }

        val reloadedSame = withTimeout(5_000L) {
            vm2.uiState.first { it.isOngoingStateLoaded && it.notifications.size == 1 }
        }
        assertEquals(0, reloadedSame.badgeNotificationCount)
        assertTrue(reloadedSame.isOngoingCollapsed)

        // Content changes -> badge reappears
        repo2.onNotificationsChanged(
            arrayOf(ongoingSbn(context, title = "VPN", text = "Disconnected", postTimeMs = 3_000_000L)),
        )
        val changed = withTimeout(5_000L) {
            vm2.uiState.first { it.badgeNotificationCount == 1 }
        }
        assertEquals(1, changed.badgeNotificationCount)
        assertEquals(1, changed.unseenOngoingCount)
        collectorJob2.cancel()
    }

    private fun ongoingSbn(
        context: Context,
        title: String,
        text: String,
        postTimeMs: Long = 1_000_000L,
    ): StatusBarNotification {
        val notification = Notification.Builder(context, "svc")
            .setContentTitle(title)
            .setContentText(text)
            .setOngoing(true)
            .build()
        return StatusBarNotification(
            "com.example.vpn",
            "com.example.vpn",
            1,
            null,
            1000,
            0,
            0,
            notification,
            UserHandle.getUserHandleForUid(1000),
            postTimeMs,
        )
    }
}
