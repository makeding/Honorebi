package com.beeregg2001.komorebi.ui.player

import android.view.SurfaceView
import android.view.WindowManager
import androidx.activity.compose.LocalActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.Player
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.beeregg2001.komorebi.data.resolveSettingsRepository
import moe.huggy.honorebi.ui.mobile.LocalMobilePlayer

/** Owns only PlayerView attachment. Geometry, crop and focus stay in the calling scene. */
@Composable
fun PlayerSurface(
    player: Player?,
    modifier: Modifier = Modifier,
    resizeMode: Int = AspectRatioFrameLayout.RESIZE_MODE_FIT,
    drmEnabled: Boolean? = null,
    onViewCreated: (PlayerView) -> Unit = {},
    onViewUpdated: (PlayerView) -> Unit = {}
) {
    val context = LocalContext.current
    val repository = remember(context) { resolveSettingsRepository(context) }
    val repoDrmEnabled by repository.playerDrmEnabled.collectAsStateWithLifecycle(initialValue = null)
    val isDrmEnabled = drmEnabled ?: repoDrmEnabled ?: return

    val systemSleepAllowed by com.beeregg2001.komorebi.ui.screensaver.ScreensaverInteractionTracker.systemSleepAllowed.collectAsStateWithLifecycle()
    val mobile = LocalMobilePlayer.current
    val holdPlayerView = mobile == null && !systemSleepAllowed
    // A detached AndroidView can no longer notify the phone window to drop its
    // screen-on flag. Scope that flag to the foreground video page instead.
    if (mobile != null && !mobile.mini && !mobile.osPip && player != null && !systemSleepAllowed) {
        val window = checkNotNull(LocalActivity.current).window
        LifecycleResumeEffect(window) {
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            onPauseOrDispose { window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
        }
    }
    // Keep the scene's focus target on a Compose layout. AndroidView's native
    // focus interop cannot focus a controller-free PlayerView on Android TV.
    Box(modifier = modifier, propagateMinConstraints = true) {
        key(isDrmEnabled) {
            AndroidView(
                factory = { ctx ->
                    PlayerView(ctx).apply {
                        this.player = player
                        useController = false
                        keepScreenOn = holdPlayerView
                        this.resizeMode = resizeMode
                        (videoSurfaceView as? SurfaceView)?.setSecure(isDrmEnabled)
                        onViewCreated(this)
                    }
                },
                update = { view ->
                    if (view.player !== player) view.player = player
                    if (view.resizeMode != resizeMode) view.resizeMode = resizeMode
                    view.keepScreenOn = holdPlayerView
                    onViewUpdated(view)
                },
                onRelease = { view ->
                    view.player = null
                    view.keepScreenOn = false
                },
                modifier = Modifier.matchParentSize()
            )
        }
    }
}
