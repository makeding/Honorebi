package com.beeregg2001.komorebi.util

import android.app.Application
import android.content.Intent
import android.os.Process
import androidx.core.content.IntentCompat
import androidx.test.core.app.ApplicationProvider
import com.beeregg2001.komorebi.MainActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [28])
class AppRestartTest {

    @Test
    fun buildMainRestartIntentTargetsMainActivityWithCleanTaskFlags() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val intent = AppRestart.buildMainRestartIntent(context)

        assertEquals(Intent.ACTION_MAIN, intent.action)
        assertTrue(intent.hasCategory(Intent.CATEGORY_LAUNCHER))
        assertEquals(MainActivity::class.java.name, intent.component?.className)
        val expectedFlags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
        assertEquals(expectedFlags, intent.flags and expectedFlags)
    }

    @Test
    fun createPhoenixIntentTargetsAppRestartActivityAndEmbedsMainRestartIntent() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val phoenixIntent = AppRestart.createPhoenixIntent(context)

        assertEquals(AppRestartActivity::class.java.name, phoenixIntent.component?.className)
        assertTrue((phoenixIntent.flags and Intent.FLAG_ACTIVITY_NEW_TASK) != 0)
        assertEquals(Process.myPid(), phoenixIntent.getIntExtra(AppRestart.EXTRA_MAIN_PID, -1))

        val embedded = IntentCompat.getParcelableExtra(
            phoenixIntent,
            AppRestart.EXTRA_RESTART_INTENT,
            Intent::class.java,
        )
        assertNotNull(embedded)
        assertEquals(MainActivity::class.java.name, embedded?.component?.className)
    }

    @Test
    fun isRestartProcessReturnsFalseInMainTestProcess() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        assertFalse(AppRestart.isRestartProcess(context))
    }
}
