package moe.huggy.honorebi.data.honolink

import android.content.Context
import com.beeregg2001.komorebi.data.JellyfinSettingsSnapshot
import com.beeregg2001.komorebi.data.SettingsRepository
import com.beeregg2001.komorebi.data.auth.HonomiSessionStore
import com.beeregg2001.komorebi.data.auth.honomiDeviceName
import com.beeregg2001.komorebi.data.profile.ProfileRepository
import com.beeregg2001.komorebi.data.profile.ProfileSessionCoordinator
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import okhttp3.Interceptor
import okhttp3.Response
import org.json.JSONObject
import java.io.IOException
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
internal class JellyfinHonoLink @Inject constructor(
    @ApplicationContext private val context: Context,
    private val transport: HonoLinkClient,
    private val keys: HonomiSessionStore,
    private val settings: SettingsRepository,
    private val profiles: ProfileRepository,
    private val coordinator: ProfileSessionCoordinator,
) : JellyfinConnector {
    private val storage = context.getSharedPreferences("jellyfin_honolink", Context.MODE_PRIVATE)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    override val state = MutableStateFlow<LinkState>(LinkState.Idle)
    private var job: Job? = null
    private var flight: CompletableDeferred<DirectTransport>? = null
    private var paused = false

    private var attemptedLogin: Pair<String, JellyfinSettingsSnapshot>? = null

    @Synchronized internal fun pluginChanged(failure: LinkState.Failed?) {
        val wasActive = state.value != LinkState.Idle
        job?.cancel()
        job = null
        flight?.completeExceptionally(IOException("Jellyfin HonoLink unavailable"))
        flight = null
        state.value = if (wasActive && failure != null) failure else LinkState.Idle
    }

    @Synchronized override fun disconnect() {
        paused = state.value == LinkState.Connected
        job?.cancel()
        job = null
        flight = null
        state.value = LinkState.Idle
    }

    override suspend fun forget(): Boolean {
        val url = settings.jellyfinSettingsSnapshot().url
        if (!url.endsWith(".jellyfin.honolink.invalid:8096")) return false
        disconnect()
        storage.edit().remove(url).commit()
        return true
    }

    private fun unlocked(profile: String): Boolean = profiles.activeProfileId.value == profile &&
        !profiles.activeProfile.value.isGuest && !profiles.isProfileGateLocked.value

    override fun start(pair: Boolean): Deferred<DirectTransport> = connect(pair, null)

    @Synchronized private fun connect(pair: Boolean, login: JellyfinSettingsSnapshot?): Deferred<DirectTransport> {
        val automatic = login != null
        if (automatic && paused) throw IOException("HonoLink paused")
        flight?.let { return it }
        paused = false
        val profile = profiles.activeProfileId.value
        if (automatic) {
            HonoLinkPlugin.automaticFailure(state.value, attemptedLogin == (profile to login))?.let {
                state.value = it
                throw IOException(it.reason)
            }
        }
        val pending = CompletableDeferred<DirectTransport>()
        flight = pending
        if (!automatic) state.value = LinkState.Connecting(LinkStage.SIGNAL)
        job = scope.launch {
            val plugin = PluginPeer(context)
            var exchange: LinkExchange? = null
            var active: DirectTransport? = null
            try {
                val before = settings.jellyfinSettingsSnapshot()
                if (!unlocked(profile) || (login != null && login != before)) throw IOException("profile")
                synchronized(this@JellyfinHonoLink) {
                    ensureActive()
                    attemptedLogin = profile to before
                }
                val (binding, key) = if (pair) null to generateMlDsa65Key() else {
                    val encrypted = storage.getString(before.url, null) ?: throw IOException("identity")
                    keys.restoreLink(before.accessToken, encrypted)
                }
                plugin.bind(automatic)
                ensureActive()
                if (!unlocked(profile)) throw IOException("profile")
                state.value = LinkState.Connecting(LinkStage.SIGNAL)
                val (signal, listener) = transport.openSignal()
                val link = LinkExchange("jellyfin", plugin, key, binding, signal, listener, state)
                exchange = link
                val established = withTimeout(if (pair) 300000L else 60000L) {
                    link.authenticate()
                    link.establish(context.honomiDeviceName())
                    val route = if (binding == null) {
                        val result = link.confirm()
                        link.control.send(JSONObject().put("type", "approved").toString())
                        result
                    } else {
                        link.control.send(JSONObject().put("type", "resume").put("token", before.accessToken).toString())
                        binding
                    }
                    val login = JSONObject(link.control.inbox.receive() as String)
                    if (login.getString("type") != "connected") throw IOException("identity")
                    val token = login.getString("token")
                    val userId = login.getString("user_id")
                    val device = login.getString("device_id")
                    val name = login.getString("user_name")
                    val fingerprint = MessageDigest.getInstance("SHA-256").digest(link.serverKey.toByteArray())
                        .take(16).joinToString("") { "%02x".format(it.toInt() and 255) }
                    val url = "https://$fingerprint.jellyfin.honolink.invalid:8096"
                    if (token.isBlank() || userId.isBlank() || device.isBlank() ||
                        (!pair && (before.url != url || before.accessToken != token || before.deviceId != device || before.userId != userId))
                    ) throw IOException("identity")
                    ensureActive()
                    if (!unlocked(profile) || settings.jellyfinSettingsSnapshot() != before) throw IOException("profile")
                    if (pair) {
                        coordinator.updateJellyfinBackendConfig(profile, false, url)
                        if (!unlocked(profile)) throw IOException("profile")
                        check(storage.edit().putString(url, keys.sealBinding(token, route.toString())).commit())
                        settings.saveJellyfinCredentials(url, name, userId, token, device)
                    } else before
                }
                signal.close(1000, null)
                plugin.connected()
                val peer = DirectTransport(plugin)
                active = peer
                state.value = LinkState.Connected
                pending.complete(peer)
                val watch = launch {
                    settings.jellyfinSettings.first { it != established }
                    plugin.disconnected.complete(Unit)
                }
                val gate = launch {
                    profiles.activeProfileId.first { it != profile }
                    plugin.disconnected.complete(Unit)
                }
                plugin.disconnected.await()
                watch.cancel()
                gate.cancel()
                state.value = LinkState.Idle
            } catch (failure: Exception) {
                if (isActive) state.value = LinkState.Failed(failure.message.orEmpty())
                pending.completeExceptionally(IOException("Jellyfin HonoLink unavailable", failure))
            } finally {
                active?.close()
                exchange?.close()
                plugin.close()
                synchronized(this@JellyfinHonoLink) {
                    if (flight === pending) {
                        job = null
                        flight = null
                    }
                }
            }
        }
        return pending
    }

    override fun request(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val url = request.url
        val profile = profiles.activeProfileId.value
        val peer = runBlocking {
            val login = settings.jellyfinSettingsSnapshot()
            val auth = request.header("Authorization")
            if (!unlocked(profile) || !login.isConfigured || login.url != "${url.scheme}://${url.host}:${url.port}" ||
                (auth != null && !auth.contains("Token=\"${login.accessToken}\""))) throw IOException("Jellyfin login changed")
            val current = connect(false, login)
            while (!current.isCompleted && !chain.call().isCanceled()) delay(100)
            if (chain.call().isCanceled() || !unlocked(profile) || settings.jellyfinSettingsSnapshot() != login)
                throw IOException("Jellyfin request canceled")
            current.await()
        }
        return peer.request(chain)
    }
}
