package moe.huggy.honorebi.data.honolink

import com.beeregg2001.komorebi.data.auth.HonomiSession
import com.beeregg2001.komorebi.data.auth.HonomiSessionStore
import com.beeregg2001.komorebi.data.network.HeaderProfileBackend
import com.beeregg2001.komorebi.data.network.HeaderProfileBackends
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import okhttp3.*
import java.io.IOException
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit

/** Route just this login's HonomiTV origin. Never resolve a virtual remote-only address. */
internal object HonoLinkRoute : Interceptor {
    val active = MutableStateFlow<LinkPeer?>(null)
    private var sessions: dagger.Lazy<HonomiSessionStore>? = null
    private var client: dagger.Lazy<out HonomiConnector>? = null
    private var jellyfin: dagger.Lazy<out JellyfinConnector>? = null
    val honomiClient get() = client?.get()
    val jellyfinClient get() = jellyfin?.get()
    private val idle = MutableStateFlow<LinkState>(LinkState.Idle)
    val state get() = honomiClient?.state ?: idle

    fun install(store: dagger.Lazy<HonomiSessionStore>, connector: dagger.Lazy<out HonomiConnector>, jellyfinConnector: dagger.Lazy<out JellyfinConnector>) {
        sessions = store
        client = connector
        jellyfin = jellyfinConnector
    }

    fun retryPermission() {
        if (HonoLinkPlugin.installed.value && state.value == LinkState.Failed("plugin_permission") &&
            sessions?.get()?.sessionFlow?.value?.honoLink != null) {
            honomiClient?.start(pair = false)
        }
    }

    fun isPrivateLanHost(host: String): Boolean {
        val h = host.trim().lowercase()
        if (h.isEmpty()) return false
        if (h == "localhost" || h.endsWith(".local") || h.endsWith(".lan") || h.endsWith(".local.konomi.tv")) {
            return true
        }
        val parts = h.split('.')
        if (parts.size == 4) {
            val a = parts[0].toIntOrNull()
            val b = parts[1].toIntOrNull()
            val c = parts[2].toIntOrNull()
            val d = parts[3].toIntOrNull()
            if (a != null && b != null && c != null && d != null &&
                a in 0..255 && b in 0..255 && c in 0..255 && d in 0..255) {
                return a == 10 ||
                    (a == 192 && b == 168) ||
                    (a == 172 && b in 16..31) ||
                    (a == 169 && b == 254) ||
                    a == 127
            }
        }
        return false
    }

    private fun originHost(origin: String): String =
        runCatching { java.net.URI(origin).host.orEmpty() }.getOrDefault("")

    fun onWake() {
        val session = sessions?.get()?.sessionFlow?.value ?: return
        if (session.honoLink == null) return
        val isRemoteOnly = session.origin.endsWith(".honolink.invalid:7000")
        val isCellularLan = honomiClient?.isCellularOnly() == true && isPrivateLanHost(originHost(session.origin))
        if (isRemoteOnly || isCellularLan) {
            honomiClient?.connectAutomatically(session)
        }
    }

    fun onNetworkChanged(isCellularOnly: Boolean = honomiClient?.isCellularOnly() == true) {
        val session = sessions?.get()?.sessionFlow?.value ?: return
        if (session.honoLink == null) return
        val isRemoteOnly = session.origin.endsWith(".honolink.invalid:7000")
        if (isRemoteOnly || (isCellularOnly && isPrivateLanHost(originHost(session.origin)))) {
            honomiClient?.connectAutomatically(session)
        }
    }

    // OkHttp runs network interceptors after DNS, TCP and TLS but before sending
    // the request. Once reached, never replay a write or turn a read error into a dial.
    private class Attempt { var connected = false }
    val directConnection = Interceptor { chain ->
        chain.request().tag(Attempt::class.java)?.connected = true
        chain.proceed(chain.request())
    }

    fun unavailable(failure: Throwable): Boolean = failure is ConnectException ||
        failure is UnknownHostException || failure is NoRouteToHostException || failure is SocketTimeoutException

    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val url = request.url
        val backend = request.tag(HeaderProfileBackend::class.java)?.id
        if (url.host.endsWith(".jellyfin.honolink.invalid")) {
            if (backend != null && backend != HeaderProfileBackends.JELLYFIN) throw IOException("Unexpected backend")
            return jellyfinClient?.request(chain) ?: throw IOException("HonoLink is disconnected")
        }
        val remoteOnly = url.host.endsWith(".honolink.invalid")
        val origin = "${url.scheme}://${url.host}:${url.port}"
        val session = sessions?.get()?.sessionFlow?.value
        if (session?.honoLink == null || session.origin != origin || !url.encodedPath.startsWith("/api/") ||
            (backend != null && backend != HeaderProfileBackends.KONOMITV) ||
            url.encodedPath.startsWith("/api/users/device-auth") || url.encodedPath == "/api/users/me/honolink-upgrade" ||
            request.header("Upgrade").equals("websocket", ignoreCase = true)
        ) {
            if (remoteOnly) throw IOException("HonoLink is disconnected")
            return chain.proceed(request)
        }
        val auth = request.header("Authorization")
        if (auth != null && auth != "Bearer ${session.token}") throw IOException("HonoLink login changed")
        val peer = active.value?.takeIf { it.session == session }
        if (peer != null) return peer.request(chain)
        val skipDirectLan = !remoteOnly && isPrivateLanHost(url.host) && honomiClient?.isCellularOnly() == true
        if (!remoteOnly && !skipDirectLan) {
            val attempt = Attempt()
            try {
                val direct = request.newBuilder().tag(Attempt::class.java, attempt).build()
                val timeout = chain.connectTimeoutMillis()
                val maxDirectTimeout = if (isPrivateLanHost(url.host)) 1500 else 3000
                return chain.withConnectTimeout(if (timeout in 1..maxDirectTimeout) timeout else maxDirectTimeout, TimeUnit.MILLISECONDS).proceed(direct)
            } catch (failure: IOException) {
                if (attempt.connected || !unavailable(failure) || chain.call().isCanceled()) throw failure
            }
        }
        if (chain.call().isCanceled() || url.encodedPath == "/api/users/me/sessions/current") throw IOException("HonoLink disconnected")
        val connected = runBlocking {
            val pending = honomiClient?.connectAutomatically(session) ?: return@runBlocking null
            while (!pending.isCompleted && !chain.call().isCanceled()) delay(100)
            if (chain.call().isCanceled()) null else pending.await()
        } ?: throw IOException("HonoLink unavailable")
        if (connected.session.token != session.token || connected.session.origin != origin) throw IOException("HonoLink login changed")
        return connected.request(chain)
    }
}
