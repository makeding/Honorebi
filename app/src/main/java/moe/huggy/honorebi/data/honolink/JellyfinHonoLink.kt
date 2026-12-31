package moe.huggy.honorebi.data.honolink

import android.content.Context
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
import org.bouncycastle.crypto.params.Ed25519PrivateKeyParameters
import org.json.JSONObject
import java.io.IOException
import java.security.MessageDigest
import java.security.SecureRandom
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class JellyfinHonoLink @Inject constructor(
    @ApplicationContext private val context: Context,
    private val transport: HonoLinkClient,
    private val keys: HonomiSessionStore,
    private val settings: SettingsRepository,
    private val profiles: ProfileRepository,
    private val coordinator: ProfileSessionCoordinator,
) {
    private val storage = context.getSharedPreferences("jellyfin_honolink", Context.MODE_PRIVATE)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    val state = MutableStateFlow<LinkState>(LinkState.Idle)
    private var approval = CompletableDeferred<Unit>()
    private var job: Job? = null
    private var flight: CompletableDeferred<DirectTransport>? = null
    private var paused = false

    fun confirm() {
        if (state.value is LinkState.Verify) approval.complete(Unit)
    }

    @Synchronized fun disconnect() {
        paused = state.value == LinkState.Connected
        job?.cancel()
        job = null
        flight = null
        state.value = LinkState.Idle
    }

    internal suspend fun forget(): Boolean {
        val url = settings.jellyfinSettingsSnapshot().url
        if (!url.endsWith(".jellyfin.honolink.invalid:8096")) return false
        disconnect()
        storage.edit().remove(url).commit()
        return true
    }

    private fun unlocked(profile: String): Boolean = profiles.activeProfileId.value == profile &&
        !profiles.activeProfile.value.isGuest && !profiles.isProfileGateLocked.value

    @Synchronized internal fun start(pair: Boolean, automatic: Boolean = false): Deferred<DirectTransport> {
        if (automatic && paused) throw IOException("HonoLink paused")
        flight?.let { return it }
        paused = false
        val profile = profiles.activeProfileId.value
        val pending = CompletableDeferred<DirectTransport>()
        val accepted = CompletableDeferred<Unit>()
        approval = accepted
        flight = pending
        state.value = LinkState.Connecting(LinkStage.SIGNAL)
        job = scope.launch {
            var exchange: LinkExchange? = null
            var active: DirectTransport? = null
            try {
                val before = settings.jellyfinSettingsSnapshot()
                if (!unlocked(profile)) throw IOException("profile")
                val binding = if (pair) null else {
                    val encrypted = storage.getString(before.url, null) ?: throw IOException("identity")
                    JSONObject(keys.openBinding(before.accessToken, encrypted))
                }
                val key = if (binding == null) Ed25519PrivateKeyParameters(SecureRandom())
                    else Ed25519PrivateKeyParameters(binding.getString("key").decoded(), 0)
                val (signal, listener) = transport.openSignal()
                val link = LinkExchange("jellyfin", key, binding, signal, listener, state, accepted)
                exchange = link
                val established = withTimeout(if (pair) 300000L else 60000L) {
                    link.authenticate()
                    link.establish(context.honomiDeviceName(), transport.factory)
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
                val peer = DirectTransport(link.pc)
                active = peer
                state.value = LinkState.Connected
                pending.complete(peer)
                val watch = launch {
                    settings.jellyfinSettings.first { it != established }
                    link.negotiation.disconnected.complete(Unit)
                }
                val gate = launch {
                    profiles.activeProfileId.first { it != profile }
                    link.negotiation.disconnected.complete(Unit)
                }
                link.negotiation.disconnected.await()
                watch.cancel()
                gate.cancel()
                state.value = LinkState.Idle
            } catch (failure: Exception) {
                if (isActive) state.value = LinkState.Failed(failure.message.orEmpty())
                pending.completeExceptionally(IOException("Jellyfin HonoLink unavailable", failure))
            } finally {
                active?.close()
                exchange?.close()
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

    internal fun request(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val url = request.url
        val profile = profiles.activeProfileId.value
        val peer = runBlocking {
            val login = settings.jellyfinSettingsSnapshot()
            val auth = request.header("Authorization")
            if (!unlocked(profile) || !login.isConfigured || login.url != "${url.scheme}://${url.host}:${url.port}" ||
                (auth != null && !auth.contains("Token=\"${login.accessToken}\""))) throw IOException("Jellyfin login changed")
            val current = start(false, automatic = true)
            while (!current.isCompleted && !chain.call().isCanceled()) delay(100)
            if (chain.call().isCanceled() || !unlocked(profile) || settings.jellyfinSettingsSnapshot() != login)
                throw IOException("Jellyfin request canceled")
            current.await()
        }
        return peer.request(chain)
    }
}
