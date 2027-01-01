package com.beeregg2001.komorebi

import android.app.ActivityManager
import android.app.PendingIntent
import android.app.PictureInPictureParams
import android.app.RemoteAction
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Rect
import android.graphics.drawable.Icon
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
import android.util.Rational
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.WindowManager
import android.annotation.SuppressLint
import androidx.appcompat.app.AppCompatActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.SystemBarStyle
import androidx.activity.viewModels
import androidx.annotation.RequiresApi
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.compose.runtime.*
import androidx.media3.common.util.UnstableApi
import com.beeregg2001.komorebi.navigation.DeepLinkDispatcher
import moe.huggy.honorebi.device.isTelevisionDevice
import moe.huggy.honorebi.device.isPhysicalDpad
import moe.huggy.honorebi.ui.mobile.MobileRootScreen
import moe.huggy.honorebi.ui.display.ExternalDisplaySession
import moe.huggy.honorebi.ui.input.LocalRemoteInputHost
import moe.huggy.honorebi.ui.input.RemoteInputHost
import moe.huggy.honorebi.ui.input.isScreensaverMediaKey
import com.beeregg2001.komorebi.ui.theme.KomorebiTheme
import com.beeregg2001.komorebi.ui.main.MainRootScreen
import com.beeregg2001.komorebi.ui.main.OsPipPolicy
import com.beeregg2001.komorebi.ui.screensaver.ScreensaverInteractionTracker
import com.beeregg2001.komorebi.viewmodel.ChannelViewModel
import com.beeregg2001.komorebi.viewmodel.EpgViewModel
import com.beeregg2001.komorebi.viewmodel.HomeViewModel
import com.beeregg2001.komorebi.viewmodel.RecordViewModel
import dagger.hilt.android.AndroidEntryPoint
import com.beeregg2001.komorebi.util.AppUpdater
import com.beeregg2001.komorebi.util.UpdateState
import moe.huggy.honorebi.data.honolink.HonoLinkInstallState
import moe.huggy.honorebi.data.honolink.HonoLinkInstaller
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.launch

@AndroidEntryPoint
class MainActivity : AppCompatActivity() {

    @Inject lateinit var appUpdater: AppUpdater
    @Inject lateinit var honoLinkInstaller: HonoLinkInstaller
    @Inject lateinit var deepLinkDispatcher: DeepLinkDispatcher

    private val television by lazy { isTelevisionDevice() }
    private var useTvUi by mutableStateOf(false)
    private var showTvPrompt by mutableStateOf(false)
    private var tvPromptHandled = false
    private val inputHost by lazy { RemoteInputHost() }
    internal val remoteInput get() = inputHost.dispatcher

    private val homeIntentVersionState = mutableIntStateOf(0)
    private var homeIntentVersion by homeIntentVersionState
    private var settingsIntentVersion by mutableIntStateOf(0)
    private var openOfflineDownloadsTick by mutableIntStateOf(0)
    private var shortcutDestination by mutableStateOf<Pair<Int, String>?>(null)
    var cecHomeAction: (() -> Unit)? = null
    var cecSettingsAction: (() -> Unit)? = null
    var cecKeyAction: ((KeyEvent) -> Boolean)? = null
    private val homeKeyReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                "moe.huggy.tvtweaks.action.HOME" -> {
                    context?.let(com.beeregg2001.komorebi.ui.setting.LauncherEnvironmentDetector::markTvTweaksHomeActive)
                    if (shouldSuppressStandbyHomeIntent("tvtweaks.HOME")) return
                    val cecAction = cecHomeAction
                    if (cecAction != null) cecAction() else homeIntentVersion++
                }
                "moe.huggy.tvtweaks.action.SETTINGS" -> {
                    val cecAction = cecSettingsAction
                    if (cecAction != null) cecAction() else settingsIntentVersion++
                }
            }
        }
    }
    private val powerManager: PowerManager? by lazy {
        getSystemService(PowerManager::class.java)
    }
    private var stoppedDuringStandby = false
    private var pendingStandbyWakeHomeGraceUntilUptimeMs = 0L
    private var isInOsPip by mutableStateOf(false)
    private val osPipDismissEvents = MutableSharedFlow<Unit>(extraBufferCapacity = 8)
    private var osPipEligible = false
    private var osPipAutoEnter = false
    private var osPipIsPlaying = false
    private var osPipCanSeek = false
    private var pipSourceRectHint: Rect? = null
    private var pipTogglePlayPause: (() -> Unit)? = null
    private var pipSeekRelativeMs: ((Long) -> Unit)? = null
    private var lastInternalLaunchUptime = 0L
    private var stoppedWhileInPip = false
    private var exitingOsPipAwaitingResume = false

    private val pipActionReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                ACTION_PIP_PLAY_PAUSE -> pipTogglePlayPause?.invoke()
                ACTION_PIP_REWIND -> pipSeekRelativeMs?.invoke(-10_000L)
                ACTION_PIP_FORWARD -> pipSeekRelativeMs?.invoke(10_000L)
            }
        }
    }

    private val hasPipFeature: Boolean by lazy {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (!useTvUi) {
            if (!tvPromptHandled && ExternalDisplaySession.current == null && event.isPhysicalDpad()) {
                if (event.action == KeyEvent.ACTION_UP && !event.isCanceled) {
                    tvPromptHandled = true
                    showTvPrompt = true
                }
                return true
            }
            return super.dispatchKeyEvent(event)
        }
        if (cecKeyAction?.invoke(event) == true) return true
        if (event.action == KeyEvent.ACTION_DOWN && !event.isScreensaverMediaKey()) {
            ScreensaverInteractionTracker.onUserInteraction()
        }
        return super.dispatchKeyEvent(event)
    }

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        if (useTvUi && event.actionMasked == MotionEvent.ACTION_DOWN) ScreensaverInteractionTracker.onUserInteraction()
        return super.dispatchTouchEvent(event)
    }

    // Hiltが自動的にRepositoryを注入済みのViewModelを作成します
    // これらはlazyプロパティであり、アクセスされる（MainRootScreenに渡される）までインスタンス化されません。
    private val channelViewModel: ChannelViewModel by viewModels()
    private val epgViewModel: EpgViewModel by viewModels()
    private val homeViewModel: HomeViewModel by viewModels()
    private val recordViewModel: RecordViewModel by viewModels()


    @UnstableApi
    // java.time は desugar により API 24 から利用可能にしている。
    @SuppressLint("NewApi")
    override fun onCreate(savedInstanceState: Bundle?) {
        setTheme(R.style.Theme_Komorebi)
        super.onCreate(savedInstanceState)
        moe.huggy.honorebi.data.honolink.HonoLinkPlugin.attach(this)
        useTvUi = television || savedInstanceState?.getBoolean("useTvUi") == true
        if (!useTvUi) {
            val transparent = SystemBarStyle.auto(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT)
            enableEdgeToEdge(statusBarStyle = transparent, navigationBarStyle = transparent)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) window.isNavigationBarContrastEnforced = false
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                window.attributes = window.attributes.apply {
                    layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
                }
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                window.attributes = window.attributes.apply {
                    layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                }
            }
        }
        tvPromptHandled = savedInstanceState?.getBoolean("tvPromptHandled") == true
        showTvPrompt = savedInstanceState?.getBoolean("showTvPrompt") == true
        if (television) {
            val tvTweaksFilter = IntentFilter().apply {
                addAction("moe.huggy.tvtweaks.action.HOME")
                addAction("moe.huggy.tvtweaks.action.SETTINGS")
            }
            ContextCompat.registerReceiver(this, homeKeyReceiver,
                tvTweaksFilter, ContextCompat.RECEIVER_EXPORTED)
        }

        val launchedFromDeepLink = savedInstanceState == null && deepLinkDispatcher.dispatch(intent)
        if (savedInstanceState == null) {
            handleShortcutAction(intent?.action)
        }

        val pipFilter = IntentFilter().apply {
            addAction(ACTION_PIP_PLAY_PAUSE)
            addAction(ACTION_PIP_REWIND)
            addAction(ACTION_PIP_FORWARD)
        }
        ContextCompat.registerReceiver(
            this,
            pipActionReceiver,
            pipFilter,
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.RESUMED) {
                launch {
                    appUpdater.updateState.collect { update ->
                        if (update is UpdateState.AwaitingInstallConfirmation) {
                            appUpdater.launchInstallConfirmation(this@MainActivity)
                        }
                    }
                }
                launch {
                    honoLinkInstaller.state.collect { install ->
                        if (install is HonoLinkInstallState.AwaitingConfirmation) {
                            honoLinkInstaller.launchInstallConfirmation(this@MainActivity)
                        }
                    }
                }
            }
        }

        setContent {
            if (!useTvUi) {
                MobileRootScreen(
                    deepLinkRequests = deepLinkDispatcher.requests,
                    openOfflineDownloadsTick = openOfflineDownloadsTick,
                    shortcutAction = shortcutDestination,
                    isInOsPip = isInOsPip,
                    dismissPip = osPipDismissEvents,
                    onPipState = ::setPipState,
                    onPipActions = ::setPipActions,
                    showTvPrompt = showTvPrompt,
                    onTvPromptResult = { confirmed ->
                        showTvPrompt = false
                        if (confirmed) {
                            inputHost.start(window)
                            useTvUi = true
                        }
                    },
                )
                return@setContent
            }
            CompositionLocalProvider(LocalRemoteInputHost provides inputHost) {
                KomorebiTheme {
                    // アプリのメインナビゲーション
                    MainRootScreen(
                        channelViewModel = channelViewModel,
                        epgViewModel = epgViewModel,
                        homeViewModel = homeViewModel,
                        recordViewModel = recordViewModel,
                        homeIntentVersion = homeIntentVersion,
                        latestHomeIntentVersion = { homeIntentVersionState.intValue },
                        settingsIntentVersion = settingsIntentVersion,
                        launchedFromDeepLink = launchedFromDeepLink,
                        deepLinkRequests = deepLinkDispatcher.requests,
                        onRemotePlaybackOpened = ::showRemotePlayback,
                        isInOsPip = isInOsPip,
                        osPipDismissEvents = osPipDismissEvents.asSharedFlow(),
                        onOsPipStateChanged = ::setPipState,
                        onRegisterPipTransportActions = ::setPipActions,
                        onInternalActivityLaunch = { lastInternalLaunchUptime = SystemClock.uptimeMillis() },
                        onExitApp = ::finish
                    )
                }
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putBoolean("useTvUi", useTvUi)
        outState.putBoolean("tvPromptHandled", tvPromptHandled)
        outState.putBoolean("showTvPrompt", showTvPrompt)
        super.onSaveInstanceState(outState)
    }

    override fun onStart() {
        super.onStart()
        if (useTvUi) inputHost.start(window)
    }

    override fun onDestroy() {
        if (television) runCatching { unregisterReceiver(homeKeyReceiver) }
        runCatching { unregisterReceiver(pipActionReceiver) }
        super.onDestroy()
    }

    @RequiresApi(Build.VERSION_CODES.O)
    private fun buildPictureInPictureParams(): PictureInPictureParams {
        val actions = buildList {
            if (osPipCanSeek) {
                add(
                    RemoteAction(
                        Icon.createWithResource(this@MainActivity, android.R.drawable.ic_media_rew),
                        "10秒戻す",
                        "10秒戻す",
                        PendingIntent.getBroadcast(
                            this@MainActivity,
                            REQ_PIP_REWIND,
                            Intent(ACTION_PIP_REWIND).setPackage(packageName),
                            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                        ),
                    )
                )
            }
            add(
                RemoteAction(
                    Icon.createWithResource(
                        this@MainActivity,
                        if (osPipIsPlaying) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play,
                    ),
                    if (osPipIsPlaying) "一時停止" else "再生",
                    if (osPipIsPlaying) "一時停止" else "再生",
                    PendingIntent.getBroadcast(
                        this@MainActivity,
                        REQ_PIP_PLAY_PAUSE,
                        Intent(ACTION_PIP_PLAY_PAUSE).setPackage(packageName),
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                    ),
                )
            )
            if (osPipCanSeek) {
                add(
                    RemoteAction(
                        Icon.createWithResource(this@MainActivity, android.R.drawable.ic_media_ff),
                        "10秒進む",
                        "10秒進む",
                        PendingIntent.getBroadcast(
                            this@MainActivity,
                            REQ_PIP_FORWARD,
                            Intent(ACTION_PIP_FORWARD).setPackage(packageName),
                            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                        ),
                    )
                )
            }
        }
        return PictureInPictureParams.Builder()
            .setAspectRatio(Rational(16, 9))
            .setActions(actions)
            .apply {
                pipSourceRectHint?.takeIf { !it.isEmpty }?.let { setSourceRectHint(it) }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    setAutoEnterEnabled(osPipEligible && osPipAutoEnter && osPipIsPlaying)
                    setSeamlessResizeEnabled(true)
                }
            }
            .build()
    }

    internal fun updatePipSourceRectHint(rect: Rect?) {
        val normalized = rect?.takeIf { !it.isEmpty }
        if (pipSourceRectHint == normalized) return
        pipSourceRectHint = normalized
        if (osPipEligible) updatePictureInPictureParams()
    }

    internal fun enterPipIfEligible(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O || !hasPipFeature) return false
        if (!osPipEligible || isInOsPip || isInPictureInPictureMode) return false
        return runCatching { enterPictureInPictureMode(buildPictureInPictureParams()) }.getOrDefault(false)
    }

    private fun setPipState(eligible: Boolean, autoEnter: Boolean, playing: Boolean, canSeek: Boolean) {
        osPipEligible = eligible
        osPipAutoEnter = autoEnter
        osPipIsPlaying = playing
        osPipCanSeek = canSeek
        updatePictureInPictureParams()
    }

    private fun setPipActions(toggle: () -> Unit, seek: (Long) -> Unit) {
        pipTogglePlayPause = toggle
        pipSeekRelativeMs = seek
    }

    private fun updatePictureInPictureParams() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && hasPipFeature) {
            runCatching { setPictureInPictureParams(buildPictureInPictureParams()) }
        }
    }

    @Deprecated("Deprecated in Java")
    override fun startActivityForResult(intent: Intent, requestCode: Int, options: Bundle?) {
        lastInternalLaunchUptime = SystemClock.uptimeMillis()
        super.startActivityForResult(intent, requestCode, options)
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        val msSinceInternalLaunch = if (lastInternalLaunchUptime > 0L) {
            SystemClock.uptimeMillis() - lastInternalLaunchUptime
        } else {
            null
        }
        val alreadyInPip = isInOsPip ||
            (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N && isInPictureInPictureMode)
        if (Build.VERSION.SDK_INT in Build.VERSION_CODES.O until Build.VERSION_CODES.S &&
            OsPipPolicy.shouldEnter(
                sdkInt = Build.VERSION.SDK_INT,
                hasPipFeature = hasPipFeature,
                eligible = osPipEligible && osPipAutoEnter && osPipIsPlaying,
                alreadyInPip = alreadyInPip,
                msSinceInternalLaunch = msSinceInternalLaunch,
            )
        ) {
            runCatching {
                enterPictureInPictureMode(buildPictureInPictureParams())
            }
        }
    }

    override fun onPictureInPictureModeChanged(
        isInPictureInPictureMode: Boolean,
        newConfig: Configuration,
    ) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        val wasInPip = isInOsPip
        isInOsPip = isInPictureInPictureMode
        if (isInPictureInPictureMode) {
            stoppedWhileInPip = false
            exitingOsPipAwaitingResume = false
        } else {
            if (OsPipPolicy.isDismissal(
                    stillInPip = false,
                    atLeastStarted = lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED),
                    stoppedWhileInPip = stoppedWhileInPip,
                )
            ) {
                osPipDismissEvents.tryEmit(Unit)
                exitingOsPipAwaitingResume = false
            } else if (wasInPip) {
                exitingOsPipAwaitingResume = true
            }
            stoppedWhileInPip = false
        }
    }

    private fun shouldSuppressStandbyHomeIntent(source: String): Boolean {
        if (powerManager?.isInteractive == false) {
            Log.i(TAG, "Suppressing $source while non-interactive")
            return true
        }
        if (stoppedDuringStandby) {
            stoppedDuringStandby = false
            pendingStandbyWakeHomeGraceUntilUptimeMs = 0L
            Log.i(TAG, "Suppressing $source right after standby")
            return true
        }
        val now = SystemClock.uptimeMillis()
        if (pendingStandbyWakeHomeGraceUntilUptimeMs > now) {
            pendingStandbyWakeHomeGraceUntilUptimeMs = 0L
            Log.i(TAG, "Suppressing wake-up $source within grace window")
            return true
        }
        return false
    }

    override fun onPause() {
        super.onPause()
        if (powerManager?.isInteractive == false) {
            stoppedDuringStandby = true
        }
    }

    override fun onResume() {
        super.onResume()
        if (stoppedDuringStandby) {
            stoppedDuringStandby = false
            pendingStandbyWakeHomeGraceUntilUptimeMs = SystemClock.uptimeMillis() + WAKE_HOME_INTENT_GRACE_MS
        }
        exitingOsPipAwaitingResume = false
        stoppedWhileInPip = false
        appUpdater.onHostResumed()
        honoLinkInstaller.onHostResumed()
    }

    override fun onStop() {
        if (useTvUi) inputHost.stop()
        super.onStop()
        if (powerManager?.isInteractive == false) {
            stoppedDuringStandby = true
        }
        if (isInOsPip) {
            stoppedWhileInPip = true
        } else if (exitingOsPipAwaitingResume) {
            exitingOsPipAwaitingResume = false
            osPipDismissEvents.tryEmit(Unit)
        }
    }

    private fun showRemotePlayback() {
        getSystemService(ActivityManager::class.java).moveTaskToFront(taskId, 0)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.hasCategory(Intent.CATEGORY_HOME)) {
            if (!television) return
            if (shouldSuppressStandbyHomeIntent("onNewIntent.HOME")) return
            val cecAction = cecHomeAction
            if (cecAction != null) cecAction() else homeIntentVersion++
        } else if (handleShortcutAction(intent.action)) {
            Unit
        } else {
            deepLinkDispatcher.dispatch(intent)
        }
    }

    private fun handleShortcutAction(action: String?): Boolean = when (action) {
        ACTION_OPEN_OFFLINE_DOWNLOADS -> {
            openOfflineDownloadsTick++
            true
        }
        ACTION_OPEN_ON_AIR, ACTION_OPEN_RECORDINGS, ACTION_OPEN_GUIDE -> {
            shortcutDestination = ((shortcutDestination?.first ?: 0) + 1) to action
            true
        }
        else -> false
    }

    companion object {
        private const val TAG = "MainActivity"
        const val ACTION_OPEN_ON_AIR = "moe.huggy.honorebi.action.OPEN_ON_AIR"
        const val ACTION_OPEN_RECORDINGS = "moe.huggy.honorebi.action.OPEN_RECORDINGS"
        const val ACTION_OPEN_GUIDE = "moe.huggy.honorebi.action.OPEN_GUIDE"
        const val ACTION_OPEN_OFFLINE_DOWNLOADS = "moe.huggy.honorebi.action.OPEN_OFFLINE_DOWNLOADS"
        private const val WAKE_HOME_INTENT_GRACE_MS = 3_000L
        private const val ACTION_PIP_PLAY_PAUSE = "com.beeregg2001.komorebi.action.PIP_PLAY_PAUSE"
        private const val ACTION_PIP_REWIND = "com.beeregg2001.komorebi.action.PIP_REWIND"
        private const val ACTION_PIP_FORWARD = "com.beeregg2001.komorebi.action.PIP_FORWARD"
        private const val REQ_PIP_PLAY_PAUSE = 4201
        private const val REQ_PIP_REWIND = 4202
        private const val REQ_PIP_FORWARD = 4203
    }
}
