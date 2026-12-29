package com.beeregg2001.komorebi.ui.screensaver

import android.service.dreams.DreamService
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.fillMaxSize
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.beeregg2001.komorebi.data.SettingsRepository
import com.beeregg2001.komorebi.ui.theme.KomorebiTheme
import com.beeregg2001.komorebi.util.SharedGson
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

/** Android system DreamService path; the foreground app screensaver uses the same renderer. */
@AndroidEntryPoint
class ScreensaverDreamService : DreamService(), LifecycleOwner, SavedStateRegistryOwner {
    @Inject lateinit var settingsRepository: SettingsRepository
    @Inject lateinit var upcomingRecordingsSource: UpcomingRecordingsSource

    private val lifecycleRegistry = LifecycleRegistry(this)
    private val savedStateRegistryController = SavedStateRegistryController.create(this)

    override val lifecycle: Lifecycle
        get() = lifecycleRegistry

    override val savedStateRegistry: SavedStateRegistry
        get() = savedStateRegistryController.savedStateRegistry

    override fun onCreate() {
        super.onCreate()
        savedStateRegistryController.performRestore(null)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_CREATE)
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        isFullscreen = true
        isInteractive = false
        window?.decorView?.let { decorView ->
            decorView.setViewTreeLifecycleOwner(this)
            decorView.setViewTreeSavedStateRegistryOwner(this)
        }
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_START)
        setContentView(ComposeView(this).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
            setContent {
                val imagesJson by settingsRepository.screensaverImageUris.collectAsStateWithLifecycle(initialValue = "[]")
                val interval by settingsRepository.screensaverIntervalSeconds.collectAsStateWithLifecycle(initialValue = 30)
                val transition by settingsRepository.screensaverTransition.collectAsStateWithLifecycle(initialValue = "FADE")
                val showUpcoming by settingsRepository.screensaverShowUpcoming.collectAsStateWithLifecycle(initialValue = false)
                val images = rememberDreamImages(imagesJson)
                val upcoming = rememberUpcomingRecordings(
                    enabled = showUpcoming,
                    visible = true,
                    source = upcomingRecordingsSource,
                )
                KomorebiTheme {
                    ScreensaverContent(
                        imageUris = images,
                        intervalSeconds = interval,
                        transition = transition,
                        upcomingRecordings = upcoming,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
        })
    }

    override fun onDreamingStarted() {
        super.onDreamingStarted()
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
    }

    override fun onDreamingStopped() {
        if (lifecycleRegistry.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
            lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_PAUSE)
        }
        super.onDreamingStopped()
    }

    override fun onDetachedFromWindow() {
        if (lifecycleRegistry.currentState.isAtLeast(Lifecycle.State.CREATED)) {
            lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_DESTROY)
        }
        super.onDetachedFromWindow()
    }

    override fun onDestroy() {
        if (lifecycleRegistry.currentState.isAtLeast(Lifecycle.State.CREATED)) {
            lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_DESTROY)
        }
        super.onDestroy()
    }

}

@androidx.compose.runtime.Composable
private fun rememberDreamImages(json: String): List<String> = androidx.compose.runtime.remember(json) {
    runCatching { SharedGson.instance.fromJson(json, Array<String>::class.java)?.toList().orEmpty() }
        .getOrDefault(emptyList())
}
