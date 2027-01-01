package moe.huggy.honorebi.data.honolink

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.ServiceConnection
import android.os.Binder
import android.os.IBinder
import android.os.RemoteException
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.beeregg2001.komorebi.media.BackgroundPlaybackService
import dagger.Lazy
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeout
import moe.huggy.honolink.ipc.IHonoLink
import java.io.Closeable
import java.io.IOException

/** Discover the explicit transport service and request access through the plugin. */
internal object HonoLinkPlugin {
    const val PACKAGE = "moe.huggy.honolink"
    val service = ComponentName(PACKAGE, "$PACKAGE.LinkService")
    val installed = MutableStateFlow(false)
    private val grantLock = Mutex()
    private class Request(val result: CompletableDeferred<Int> = CompletableDeferred())
    private val requests = Channel<Request>(Channel.CONFLATED)
    private var pending: Request? = null
    @Volatile private var permissionRequired = false
    @Volatile private var refreshCallback: (() -> Unit)? = null

    fun isAvailable(context: Context): Boolean =
        context.packageManager.resolveService(Intent().setComponent(service), 0)?.serviceInfo?.exported == true

    fun automaticFailure(lastState: LinkState, sameLogin: Boolean): LinkState.Failed? = when {
        !installed.value -> LinkState.Failed("plugin_missing")
        sameLogin && lastState is LinkState.Failed &&
            (lastState.reason == "identity" || lastState.reason == "plugin_version") -> lastState
        permissionRequired -> LinkState.Failed("plugin_permission")
        else -> null
    }

    fun refresh() {
        refreshCallback?.invoke()
    }

    fun observe(context: Context, client: Lazy<HonoLinkClient>, jellyfin: Lazy<JellyfinHonoLink>, television: Boolean) {
        fun refresh(action: String? = null) {
            val available = isAvailable(context)
            val cleared = action == Intent.ACTION_PACKAGE_DATA_CLEARED
            if (installed.value == available && !cleared && action != Intent.ACTION_PACKAGE_ADDED) return
            installed.value = available
            permissionRequired = cleared && available
            if (action != null) {
                pending?.result?.complete(Activity.RESULT_CANCELED)
                val failure = automaticFailure(LinkState.Idle, false)
                client.get().pluginChanged(failure)
                jellyfin.get().pluginChanged(failure)
            }
            if (available && !cleared) HonoLinkRoute.onWake()
        }
        refreshCallback = { refresh() }
        refresh()
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_PACKAGE_ADDED)
            addAction(Intent.ACTION_PACKAGE_REMOVED)
            addAction(Intent.ACTION_PACKAGE_CHANGED)
            addAction(Intent.ACTION_PACKAGE_DATA_CLEARED)
            addDataScheme("package")
        }
        context.registerReceiver(object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                if (intent.data?.schemeSpecificPart != PACKAGE) return
                if (intent.action == Intent.ACTION_PACKAGE_REMOVED && intent.getBooleanExtra(Intent.EXTRA_REPLACING, false)) return
                refresh(intent.action)
            }
        }, filter)
        if (television) return
        val process = ProcessLifecycleOwner.get()
        process.lifecycleScope.launch {
            HonoLinkRoute.active.first { it != null }
            combine(process.lifecycle.currentStateFlow, BackgroundPlaybackService.isPlayingInBackground) { state, playing ->
                !state.isAtLeast(Lifecycle.State.STARTED) && !playing
            }.distinctUntilChanged().collectLatest { idle ->
                if (idle) delay(180_000)
                client.get().setBackgroundIdle(idle)
            }
        }
    }

    fun attach(activity: ComponentActivity) {
        val prompt = activity.registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            pending?.result?.complete(result.resultCode)
            pending = null
        }
        activity.lifecycleScope.launch {
            activity.repeatOnLifecycle(Lifecycle.State.RESUMED) {
                for (request in requests) {
                    if (!request.result.isActive) continue
                    if (!isAvailable(activity)) {
                        request.result.complete(Activity.RESULT_CANCELED)
                        continue
                    }
                    pending = request
                    prompt.launch(Intent().setClassName(PACKAGE, "$PACKAGE.ConsentActivity"))
                }
            }
        }
    }

    suspend fun authorize(context: Context, remote: IHonoLink, automatic: Boolean) = grantLock.withLock {
        if (remote.isAuthorized(context.packageName)) {
            permissionRequired = false
            return@withLock
        }
        permissionRequired = true
        if (automatic) throw IOException("plugin_permission")
        val request = Request()
        try {
            requests.send(request)
            if (request.result.await() != Activity.RESULT_OK || !remote.isAuthorized(context.packageName)) {
                throw IOException("plugin_permission")
            }
            permissionRequired = false
        } finally {
            request.result.cancel()
        }
    }
}

/** A separate Binder owner token and private channel sockets for each binding. */
internal class PluginPeer(private val context: Context) : ServiceConnection, Closeable {
    private val token = Binder()
    private val bound = CompletableDeferred<IHonoLink>()
    private var attached = false
    private lateinit var remote: IHonoLink
    val disconnected = CompletableDeferred<Unit>()

    override fun onServiceConnected(name: ComponentName, service: IBinder) {
        if (name != HonoLinkPlugin.service || !HonoLinkPlugin.isAvailable(context)) {
            bound.completeExceptionally(IOException("identity"))
        } else {
            bound.complete(IHonoLink.Stub.asInterface(service))
        }
    }
    override fun onServiceDisconnected(name: ComponentName) {
        bound.completeExceptionally(IOException("disconnected"))
        disconnected.complete(Unit)
    }
    override fun onBindingDied(name: ComponentName) = onServiceDisconnected(name)
    override fun onNullBinding(name: ComponentName) = onServiceDisconnected(name)

    suspend fun bind(automatic: Boolean) {
        if (!HonoLinkPlugin.isAvailable(context)) throw IOException("plugin_missing")
        attached = context.bindService(Intent().setComponent(HonoLinkPlugin.service), this, Context.BIND_AUTO_CREATE)
        if (!attached) throw IOException("plugin_missing")
        remote = withTimeout(8_000) { bound.await() }
        if (remote.apiVersion != 1) throw IOException("plugin_version")
        HonoLinkPlugin.authorize(context, remote, automatic)
    }

    fun open(label: String, flags: Int = 0): LinkChannel {
        val fd = try {
            remote.openChannel(context.packageName, token, label, flags)
        } catch (e: RemoteException) {
            throw IOException("disconnected", e)
        } catch (e: IllegalStateException) {
            throw IOException("Channel closed", e)
        }
        return LinkChannel(fd, if (label == "control") disconnected else null)
    }

    fun connected() {
        val lifecycle = ProcessLifecycleOwner.get().lifecycle
        if (lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) {
            ContextCompat.startForegroundService(context, Intent().setComponent(HonoLinkPlugin.service))
        }
    }

    override fun close() {
        if (!attached) return
        attached = false
        try {
            if (::remote.isInitialized && remote.asBinder().isBinderAlive) remote.close(token)
        } catch (_: RemoteException) {
            // Binder death has already torn down the plugin's channels.
        } finally {
            context.unbindService(this)
        }
    }
}
