package com.beeregg2001.komorebi.ui.main

import android.app.Application
import android.content.Intent
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [28])
class AppWakeStateTest {
    @get:Rule val compose = createComposeRule()

    @Test fun pauseResumeDoesNotCountAsPhysicalWake() {
        val context = RuntimeEnvironment.getApplication()
        shadowOf(context).grantPermissions("${context.packageName}.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION")
        val owner = object : LifecycleOwner {
            val registry = LifecycleRegistry(this)
            override val lifecycle: Lifecycle get() = registry
        }
        lateinit var state: AppWakeState
        compose.runOnIdle { owner.registry.currentState = Lifecycle.State.RESUMED }
        compose.setContent {
            CompositionLocalProvider(LocalLifecycleOwner provides owner) {
                state = rememberAppWakeState()
            }
        }
        compose.runOnIdle {
            assertTrue(state.isAwake)
            owner.registry.currentState = Lifecycle.State.STARTED
        }
        compose.runOnIdle {
            assertFalse(state.isAwake)
            owner.registry.currentState = Lifecycle.State.RESUMED
        }
        compose.runOnIdle {
            assertTrue(state.isAwake)
            assertEquals(0, state.generation)
            context.sendBroadcast(Intent(Intent.ACTION_SCREEN_OFF))
        }
        compose.runOnIdle {
            assertFalse(state.isAwake)
            context.sendBroadcast(Intent(Intent.ACTION_SCREEN_ON))
        }
        compose.runOnIdle { assertEquals(1, state.generation) }
    }
}
