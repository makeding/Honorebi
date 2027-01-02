package moe.huggy.honorebi.ui.display

import android.app.Activity
import android.app.ActivityManager
import android.content.Intent
import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import android.view.Display
import android.view.KeyEvent
import android.view.Window
import androidx.activity.compose.setContent
import androidx.annotation.RequiresApi
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.util.UnstableApi
import com.beeregg2001.komorebi.navigation.DeepLinkDispatcher
import com.beeregg2001.komorebi.navigation.PlaybackOpenRequest
import com.beeregg2001.komorebi.ui.main.MainRootScreen
import com.beeregg2001.komorebi.ui.screensaver.ScreensaverInteractionTracker
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.launch
import moe.huggy.honorebi.ui.input.LocalRemoteInputHost
import moe.huggy.honorebi.ui.input.RemoteInputDispatcher
import moe.huggy.honorebi.ui.input.RemoteInputHost
import moe.huggy.honorebi.ui.input.isScreensaverMediaKey
import moe.huggy.honorebi.media.LocalPlaybackAudioOutput
import moe.huggy.honorebi.media.PlaybackAudioOutput

/** A display id may be reused. Only the activity launched for this connection may own input. */
internal class TvOutput(
    val displayId: Int,
    val name: String,
    val generation: Long,
    val hasInitialHandoff: Boolean = false,
) {
    val audio = PlaybackAudioOutput()
    val openRequests = MutableSharedFlow<PlaybackOpenRequest>(extraBufferCapacity = 4)
    val handoffRequests = MutableSharedFlow<ExternalPlaybackSnapshot>(replay = 1, extraBufferCapacity = 2)
    var homeIntentVersion by mutableIntStateOf(0)
        private set

    fun returnHome() {
        homeIntentVersion++
    }

    fun open(request: PlaybackOpenRequest) {
        openRequests.tryEmit(request)
    }

    fun handoff(snapshot: ExternalPlaybackSnapshot) {
        handoffRequests.tryEmit(snapshot)
    }

    fun clearPendingHandoff() {
        handoffRequests.resetReplayCache()
    }

    private var playbackCapture: (() -> ExternalPlaybackSnapshot?)? = null
    var lastPlayback: ExternalPlaybackSnapshot? = null
        private set

    fun setPlaybackCapture(capture: (() -> ExternalPlaybackSnapshot?)?) {
        playbackCapture = capture
    }

    fun snapshotPlayback(): ExternalPlaybackSnapshot? =
        playbackCapture?.invoke()?.also { lastPlayback = it } ?: lastPlayback

    var currentMode by mutableStateOf<Display.Mode?>(null)
        private set
    var modes by mutableStateOf<List<Display.Mode>>(emptyList())
        private set
    var preferredModeId by mutableStateOf(0)
        private set

    fun updateModes(display: Display) {
        currentMode = display.mode
        modes = display.supportedModes.sortedWith(
            compareByDescending<Display.Mode> { it.physicalWidth }
                .thenByDescending { it.physicalHeight }
                .thenByDescending { it.refreshRate },
        )
        if (modes.none { it.modeId == preferredModeId }) preferredModeId = 0
    }

    fun preferMode(id: Int) {
        if (id == 0 || modes.any { it.modeId == id }) preferredModeId = id
    }

    var input by mutableStateOf<RemoteInputDispatcher?>(null)
        private set
    var restoreTask by mutableStateOf<(() -> Unit)?>(null)
        private set

    fun attach(dispatcher: RemoteInputDispatcher, restore: () -> Unit) {
        val firstAttach = restoreTask == null
        restoreTask = restore
        input = dispatcher
        if (firstAttach) ExternalDisplaySession.onOutputAttached(this)
    }

    fun detach(dispatcher: RemoteInputDispatcher) {
        if (input === dispatcher) {
            dispatcher.cancel()
            input = null
        }
    }
}

internal object ExternalDisplaySession {
    private var generation = 0L
    var hasHostedTask = false
        private set
    var current by mutableStateOf<TvOutput?>(null)
        private set
    var launchFailed by mutableStateOf(false)
        private set
    var rawPendingPhoneHandoff by mutableStateOf<PendingPhoneHandoff?>(null)
        private set
    private var phonePlaybackCapture: (() -> ExternalPlaybackSnapshot?)? = null
    private var phonePlaybackLeave: (() -> Unit)? = null

    fun registerPhonePlayback(
        capture: () -> ExternalPlaybackSnapshot?,
        leave: () -> Unit,
    ): () -> Unit {
        phonePlaybackCapture = capture
        phonePlaybackLeave = leave
        return {
            if (phonePlaybackCapture === capture) phonePlaybackCapture = null
            if (phonePlaybackLeave === leave) phonePlaybackLeave = null
        }
    }

    fun begin(displayId: Int, name: String): TvOutput {
        launchFailed = false
        val hasHandoff = phonePlaybackCapture?.invoke() != null || rawPendingPhoneHandoff != null
        return TvOutput(displayId, name, ++generation, hasInitialHandoff = hasHandoff).also { current = it }
    }

    internal fun onOutputAttached(output: TvOutput) {
        if (current !== output) return
        val phoneSnapshot = phonePlaybackCapture?.invoke()
        if (phoneSnapshot != null) {
            phonePlaybackLeave?.invoke()
            rawPendingPhoneHandoff = null
            output.handoff(phoneSnapshot)
            return
        }
        val pending = rawPendingPhoneHandoff
        if (pending != null) {
            rawPendingPhoneHandoff = null
            output.handoff(pending.snapshot)
        }
    }

    fun consumePhoneHandoff(): ExternalPlaybackSnapshot? {
        val pending = rawPendingPhoneHandoff ?: return null
        rawPendingPhoneHandoff = null
        return pending.snapshot
    }

    fun dismissPhoneHandoff() {
        rawPendingPhoneHandoff = null
    }

    fun end(output: TvOutput, failed: Boolean = false) {
        end(output, if (failed) ExternalDisplayEndReason.FAILED else ExternalDisplayEndReason.MANUAL)
    }

    fun end(output: TvOutput, reason: ExternalDisplayEndReason) {
        if (current !== output) return
        if (output.restoreTask != null) hasHostedTask = true
        val captured = if (reason == ExternalDisplayEndReason.UNPLUGGED) output.snapshotPlayback() else null
        output.input?.let(output::detach)
        current = null
        launchFailed = reason == ExternalDisplayEndReason.FAILED
        if (captured != null) {
            rawPendingPhoneHandoff = PendingPhoneHandoff(
                snapshot = captured,
                displayName = output.name,
                generation = output.generation,
            )
        }
    }

    fun dismissFailure() {
        launchFailed = false
    }
}

@Suppress("DEPRECATION")
internal fun Activity.hostDisplayId(): Int = windowManager.defaultDisplay.displayId

internal fun Window.hideExternalTvBars() {
    WindowCompat.getInsetsController(this, decorView).apply {
        systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        hide(WindowInsetsCompat.Type.systemBars())
    }
}

@RequiresApi(Build.VERSION_CODES.O)
@AndroidEntryPoint
internal class ExternalTvActivity : AppCompatActivity() {
    @Inject lateinit var deepLinks: DeepLinkDispatcher
    private val host = RemoteInputHost(onDialogShown = Window::hideExternalTvBars)
    private var output: TvOutput? = null
    private var fullscreenPending = false

    @UnstableApi
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val connection = ExternalDisplaySession.current
        if (connection == null || connection.generation != intent.getLongExtra(EXTRA_GENERATION, -1L)) {
            finishAndRemoveTask()
            return
        }
        if (hostDisplayId() != connection.displayId) {
            ExternalDisplaySession.end(connection, failed = true)
            finishAndRemoveTask()
            return
        }
        output = connection
        fullscreenPending = savedInstanceState == null
        window.hideExternalTvBars()
        lifecycleScope.launch {
            snapshotFlow { ExternalDisplaySession.current }.first { it !== connection }
            finishAndRemoveTask()
        }
        setContent {
            // Phone gestures do not reset the external display group's idle timer.
            val allowSleep by ScreensaverInteractionTracker.systemSleepAllowed.collectAsStateWithLifecycle()
            SideEffect { window.decorView.keepScreenOn = !allowSleep }
            ApplyExternalDisplayMode(window, connection.preferredModeId)
            CompositionLocalProvider(
                LocalRemoteInputHost provides host,
                LocalPlaybackAudioOutput provides connection.audio,
            ) {
                ExternalTvLayout {
                    val combinedRequests = androidx.compose.runtime.remember(deepLinks, connection) {
                        merge(deepLinks.requests, connection.openRequests)
                    }
                    MainRootScreen(
                        channelViewModel = hiltViewModel(),
                        epgViewModel = hiltViewModel(),
                        homeViewModel = hiltViewModel(),
                        recordViewModel = hiltViewModel(),
                        homeIntentVersion = connection.homeIntentVersion,
                        latestHomeIntentVersion = { connection.homeIntentVersion },
                        launchedFromDeepLink = connection.hasInitialHandoff,
                        deepLinkRequests = combinedRequests,
                        externalHandoffRequests = connection.handoffRequests,
                        onExternalHandoffConsumed = connection::clearPendingHandoff,
                        onRegisterExternalPlaybackCapture = connection::setPlaybackCapture,
                        onExitApp = { ExternalDisplaySession.end(connection, ExternalDisplayEndReason.MANUAL) },
                    )
                }
            }
        }
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    override fun onTopResumedActivityChanged(isTopResumedActivity: Boolean) {
        super.onTopResumedActivityChanged(isTopResumedActivity)
        if (!isTopResumedActivity || !fullscreenPending) return
        // Desktop windowing only accepts this request from the top activity. Do not
        // override a manual resize when focus later returns from the phone.
        fullscreenPending = false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE && isInMultiWindowMode) {
            requestFullscreenMode(FULLSCREEN_MODE_REQUEST_ENTER, null)
        }
    }

    override fun onMultiWindowModeChanged(isInMultiWindowMode: Boolean, newConfig: Configuration) {
        super.onMultiWindowModeChanged(isInMultiWindowMode, newConfig)
        if (!isInMultiWindowMode) window.hideExternalTvBars()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus && !isInMultiWindowMode) window.hideExternalTvBars()
    }

    override fun onStart() {
        super.onStart()
        val connection = output ?: return
        if (connection !== ExternalDisplaySession.current || hostDisplayId() != connection.displayId) {
            ExternalDisplaySession.end(connection)
            finishAndRemoveTask()
            return
        }
        host.start(window)
        // Keep the task identity, not this Activity, while the external window is stopped.
        val tasks = applicationContext.getSystemService(ActivityManager::class.java)
        val externalTaskId = taskId
        connection.attach(host.dispatcher) { tasks.moveTaskToFront(externalTaskId, 0) }
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.action == KeyEvent.ACTION_DOWN && !event.isScreensaverMediaKey()) {
            ScreensaverInteractionTracker.onUserInteraction()
        }
        return super.dispatchKeyEvent(event)
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        output?.let { if (hostDisplayId() != it.displayId) ExternalDisplaySession.end(it) }
    }

    override fun onStop() {
        output?.snapshotPlayback()
        output?.detach(host.dispatcher)
        host.stop()
        super.onStop()
    }

    override fun onDestroy() {
        if (!isChangingConfigurations) {
            output?.let { ExternalDisplaySession.end(it, ExternalDisplayEndReason.UNPLUGGED) }
        }
        super.onDestroy()
    }

    companion object {
        private const val EXTRA_GENERATION = "outputGeneration"

        fun launchIntent(activity: Activity, output: TvOutput): Intent =
            Intent(activity, ExternalTvActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_MULTIPLE_TASK)
                .putExtra(EXTRA_GENERATION, output.generation)
    }
}
