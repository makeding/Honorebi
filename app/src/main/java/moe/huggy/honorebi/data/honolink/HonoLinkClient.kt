package moe.huggy.honorebi.data.honolink

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.util.Base64
import moe.huggy.honolink.ipc.FrameSocket
import com.beeregg2001.komorebi.data.SettingsRepository
import com.beeregg2001.komorebi.data.auth.HonomiSession
import com.beeregg2001.komorebi.data.auth.HonomiSessionStore
import com.beeregg2001.komorebi.data.auth.honomiDeviceName
import com.beeregg2001.komorebi.data.network.HeaderProfileBackend
import com.beeregg2001.komorebi.data.network.HeaderProfileBackends
import com.beeregg2001.komorebi.data.profile.ProfileRepository
import com.beeregg2001.komorebi.data.profile.ProfileSessionCoordinator
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.selects.select
import okhttp3.OkHttpClient
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.bouncycastle.pqc.crypto.mldsa.MLDSAParameters
import org.bouncycastle.pqc.crypto.mldsa.MLDSAPrivateKeyParameters
import org.bouncycastle.pqc.crypto.mldsa.MLDSAPublicKeyParameters
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.UUID
import java.util.concurrent.TimeUnit
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec
import javax.inject.Inject
import javax.inject.Named
import javax.inject.Singleton

private const val ENCODING = Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP
private fun ByteArray.encoded(): String = Base64.encodeToString(this, ENCODING)
internal fun String.decoded(): ByteArray = Base64.decode(this, ENCODING)
private fun ByteArray.hex() = joinToString("") { "%02x".format(it.toInt() and 255) }
private fun String.digest() = MessageDigest.getInstance("SHA-256").digest(toByteArray())

internal fun HonomiSessionStore.restoreLink(token: String, encrypted: String): Pair<JSONObject, MLDSAPrivateKeyParameters> {
    try {
        val binding = JSONObject(openBinding(token, encrypted))
        if (binding.optString("key_alg") != HONOLINK_KEY_ALG || binding.optString("peer_alg") != HONOLINK_KEY_ALG ||
            binding.optString("session").isBlank() || binding.optString("peer").isBlank()) throw IOException("identity")
        return binding to loadMlDsa65Key(binding.getString("key").decoded())
    } catch (error: javax.crypto.BadPaddingException) {
        throw IOException("identity", error)
    } catch (error: org.json.JSONException) {
        throw IOException("identity", error)
    } catch (error: IllegalArgumentException) {
        throw IOException("identity", error)
    }
}

internal class Signal : WebSocketListener() {
    val opened = CompletableDeferred<Boolean>()
    val disconnected = CompletableDeferred<Unit>()
    val messages = Channel<JSONObject>(32)
    override fun onOpen(webSocket: WebSocket, response: Response) {
        opened.complete(true)
    }
    override fun onMessage(webSocket: WebSocket, text: String) {
        val message = try {
            JSONObject(text)
        } catch (_: org.json.JSONException) {
            webSocket.cancel()
            return
        }
        if (message.optString("type") == "close") disconnected.complete(Unit)
        if (!messages.trySend(message).isSuccess) webSocket.cancel()
    }
    override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
        disconnected.complete(Unit)
        if (response != null && response.code < 500) opened.completeExceptionally(IOException("denied"))
        else opened.complete(false)
        messages.close(IOException("disconnected", t))
    }
    override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
        disconnected.complete(Unit)
        messages.close(IOException("disconnected"))
        webSocket.close(code, null)
    }
    suspend fun receive(type: String): JSONObject {
        while (true) {
            val message = messages.receive()
            when (message.getString("type")) {
                type -> return message
                "pending", "sent" -> continue
                "error" -> {
                    val code = message.getString("code")
                    // Only discovery refers to a saved pairing. A PIN can also be unavailable.
                    if (type == "found" && code == "unavailable") throw IOException("identity")
                    throw IOException(code)
                }
                else -> throw IOException("disconnected")
            }
        }
    }
}

private fun WebSocket.action(type: String, vararg args: Pair<String, Any>) {
    val message = JSONObject().put("type", type).put("request_id", UUID.randomUUID().toString())
    args.forEach { (key, value) -> message.put(key, value) }
    if (!send(message.toString())) throw IOException("disconnected")
}

// Both backends use the same authenticated transport. Only the direct login exchange differs.
internal class LinkExchange(
    private val application: String,
    val plugin: PluginPeer,
    private val key: MLDSAPrivateKeyParameters,
    private val binding: JSONObject?,
    val signal: WebSocket,
    val listener: Signal,
    private val state: MutableStateFlow<LinkState>,
) {
    private val applet = "$application-honorebi"
    lateinit var id: String
        private set
    lateinit var serverKey: String
        private set
    private lateinit var peer: MLDSAPublicKeyParameters
    private lateinit var cipher: HonoLinkCipher
    lateinit var control: LinkChannel
        private set
    val publicKey = key.publicKey.encoded()
    private fun sign(text: String): String = signMlDsa65(key, text.toByteArray()).encoded()

    suspend fun authenticate(invitation: JSONObject? = null) {
        state.value = LinkState.Connecting(LinkStage.HANDSHAKE)
        val challenge = listener.receive("challenge")
        val proof = sign("HonoLink/v1/device\n$HONOLINK_KEY_ALG\n$applet\nhonorebi\n$publicKey\n${challenge.getString("nonce")}")
        signal.action("auth", "application_id" to "honorebi", "applet_id" to applet,
            "key_alg" to HONOLINK_KEY_ALG, "public_key" to publicKey, "signature" to proof)
        listener.receive("ready")
        val match = if (invitation != null) {
            signal.action("claim", "pin" to invitation.getString("pin"))
            listener.receive("matched")
        } else if (binding == null) {
            signal.action("register")
            state.value = LinkState.Pin(listener.receive("waiting").getString("pin"))
            listener.receive("matched")
        } else {
            signal.action("discover", "session" to binding.getString("session"))
            listener.receive("found")
        }
        id = match.getString("connection_id")
        serverKey = match.getString("public_key")
        if (match.optString("key_alg") != HONOLINK_KEY_ALG) throw IOException("identity")
        if (invitation != null && (serverKey != invitation.getString("public_key") ||
                invitation.optString("key_alg", HONOLINK_KEY_ALG) != HONOLINK_KEY_ALG)) throw IOException("identity")
        if (binding != null && (serverKey != binding.getString("peer") ||
                binding.optString("peer_alg") != HONOLINK_KEY_ALG)) throw IOException("identity")
        val peerBytes = serverKey.decoded()
        if (peerBytes.size != ML_DSA_65_PUBLIC_KEY_SIZE || peerBytes.encoded() != serverKey) throw IOException("identity")
        peer = MLDSAPublicKeyParameters(MLDSAParameters.ml_dsa_65, peerBytes)
        cipher = withTimeout(30000) {
            val exchange = HonoLinkHandshake(id, binding == null, publicKey, serverKey, key, peer, application)
            signal.action("handshake", "connection_id" to id, "data" to exchange.initial.encoded())
            val response = listener.receive("handshake")
            if (response.getString("connection_id") != id) throw IOException("identity")
            val (reveal, channelKeys) = exchange.finish(response.getString("data").decoded())
            signal.action("handshake", "connection_id" to id, "data" to reveal.encoded())
            channelKeys
        }
    }

    fun sendSignal(message: JSONObject) {
        val ciphertext = cipher.seal(message.toString().toByteArray())
        signal.action("signal", "connection_id" to id, "ciphertext" to ciphertext.encoded())
    }
    suspend fun receiveSignal(type: String): JSONObject {
        val frame = listener.receive("signal")
        if (frame.getString("connection_id") != id) throw IOException("identity")
        val plain = cipher.open(frame.getString("ciphertext").decoded())
        val message = JSONObject(plain.toString(Charsets.UTF_8))
        if (message.getString("type") != type) throw IOException("identity")
        return message
    }

    suspend fun establish(deviceName: String, fastProbe: Boolean = false): String {
        // 相手の鍵を初めて信頼する前に確認番号を提示し、家庭側の許可後に ICE を開始する。
        if (binding == null) {
            sendSignal(JSONObject().put("type", "device").put("name", deviceName))
            val server = receiveSignal("host").getString("name")
            state.value = LinkState.Verify(server, cipher.verification)
            receiveSignal("approved")
            sendSignal(JSONObject().put("type", "approved"))
        }
        state.value = LinkState.Connecting(LinkStage.ICE)
        val prefix = "HonoLink/e2e/1/sdp\n${cipher.context.hex()}\n"
        val flags = (if (application == "honomitv") FrameSocket.UDP_ONLY else 0) or
            (if (fastProbe) FrameSocket.QUICK_CHECK else 0)
        val channel = plugin.open("control", flags)
        control = channel
        val offer = withTimeoutOrNull(45_000) {
            select<String> {
                channel.offer.onAwait { it }
                listener.disconnected.onAwait { throw IOException("disconnected") }
            }
        } ?: throw IOException("ice_failed")
        sendSignal(JSONObject().put("type", "offer").put("sdp", offer)
            .put("signature", sign(prefix + "offer\n" + offer)))
        val answer = try {
            withTimeout(45000) {
                val payload = receiveSignal("answer")
                val text = payload.getString("sdp")
                val bytes = (prefix + "answer\n" + text).toByteArray()
                val valid = verifyMlDsa65(peer, bytes, payload.getString("signature").decoded())
                if (!valid) throw IOException("identity")
                channel.answer(text)
                select<Unit> {
                    channel.opened.onAwait { }
                    plugin.disconnected.onAwait { throw IOException("ice_failed") }
                    listener.disconnected.onAwait { throw IOException("disconnected") }
                }
                text
            }
        } catch (_: TimeoutCancellationException) {
            throw IOException("ice_failed")
        }
        return prefix + offer + "\n" + answer
    }

    suspend fun confirm(): JSONObject {
        signal.action("confirm", "connection_id" to id)
        val bound = listener.receive("bound")
        if (bound.getString("connection_id") != id) throw IOException("identity")
        return JSONObject().put("key_alg", HONOLINK_KEY_ALG).put("peer_alg", HONOLINK_KEY_ALG)
            .put("key", key.seed.encoded()).put("peer", serverKey)
            .put("session", bound.getString("session"))
    }

    fun close() {
        signal.cancel()
        if (::control.isInitialized) control.close()
    }
}

@Singleton
internal class HonoLinkClient @Inject constructor(
    @ApplicationContext private val context: Context,
    private val sessions: HonomiSessionStore,
    private val profiles: ProfileRepository,
    private val coordinator: ProfileSessionCoordinator,
    private val settings: SettingsRepository,
    @Named("access") private val access: OkHttpClient,
) : HonomiConnector {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val client by lazy { OkHttpClient.Builder().followRedirects(false).pingInterval(20, TimeUnit.SECONDS).build() }
    override val state = MutableStateFlow<LinkState>(LinkState.Idle)
    private var job: Job? = null
    private var pending: CompletableDeferred<DirectPeer?>? = null
    private var pausedLogin: String? = null
    private var attemptedLogin: Pair<String, HonomiSession?>? = null
    private var backgroundIdle = false

    @Synchronized internal fun pluginChanged(failure: LinkState.Failed?) {
        job?.cancel()
        pending?.complete(null)
        pending = null
        HonoLinkRoute.active.value = null
        state.value = if (failure != null && (state.value != LinkState.Idle || sessions.sessionFlow.value?.honoLink != null)) {
            failure
        } else LinkState.Idle
    }

    override fun isCellularOnly(): Boolean {
        val manager = context.getSystemService(ConnectivityManager::class.java) ?: return false
        val capabilities = manager.getNetworkCapabilities(manager.activeNetwork) ?: return false
        return capabilities.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) &&
            !capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) &&
            !capabilities.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) &&
            !capabilities.hasTransport(NetworkCapabilities.TRANSPORT_VPN)
    }

    @Synchronized override fun disconnect() {
        if (state.value == LinkState.Connected) pausedLogin = sessions.sessionFlow.value?.token
        job?.cancel()
        state.value = LinkState.Idle
    }

    @Synchronized
    internal fun setBackgroundIdle(idle: Boolean) {
        if (backgroundIdle == idle) return
        backgroundIdle = idle
        if (!idle) {
            HonoLinkRoute.onWake()
        } else if (pending != null || state.value == LinkState.Connected) {
            // An idle timeout is not a user disconnect. Preserve automatic resume.
            job?.cancel()
            state.value = LinkState.Idle
        }
    }

    @Synchronized
    override fun connectAutomatically(session: HonomiSession): Deferred<LinkPeer?>? {
        if (backgroundIdle || session.honoLink == null || session.token == pausedLogin || profiles.isProfileGateLocked.value ||
            sessions.sessionFlow.value != session) return null
        if (job?.isActive != true) {
            val sameLogin = attemptedLogin == (sessions.currentProfileId() to session)
            HonoLinkPlugin.automaticFailure(state.value, sameLogin)?.let {
                state.value = it
                return null
            }
        }
        HonoLinkRoute.active.value?.takeIf { it.session == session }?.let {
            return CompletableDeferred(it)
        }
        if (job?.isActive != true) start(false, automatic = true)
        return pending
    }

    private fun requestUpgrade(session: HonomiSession, publicKey: String): JSONObject {
        val request = Request.Builder()
            .url(session.origin + "/api/users/me/honolink-upgrade")
            .tag(HeaderProfileBackend::class.java, HeaderProfileBackend(HeaderProfileBackends.KONOMITV))
            .header("Authorization", "Bearer ${session.token}")
            .post(JSONObject().put("key_alg", HONOLINK_KEY_ALG).put("public_key", publicKey).toString().toRequestBody("application/json".toMediaType()))
            .build()
        return access.newBuilder().followRedirects(false).build().newCall(request).execute().use {
            if (!it.isSuccessful) {
                val detail = if (it.code == 403) JSONObject(it.body.string()).optString("detail") else ""
                throw IOException(detail)
            }
            JSONObject(it.body.string())
        }
    }

    internal suspend fun openSignal(): Pair<WebSocket, Signal> {
        for (host in listOf("hono.fleth.link", "honolink-api.huggy.moe")) {
            val listener = Signal()
            val socket = client.newWebSocket(Request.Builder().url("wss://$host/v1/pair").build(), listener)
            var connected = false
            try {
                connected = withTimeoutOrNull(8000) { listener.opened.await() } == true
                if (connected) return socket to listener
            } finally {
                if (!connected) socket.cancel()
            }
        }
        throw IOException("signal_unreachable")
    }

    @Synchronized override fun start(pair: Boolean, automatic: Boolean, upgrade: Boolean) {
        if (job?.isActive == true) return
        if (!automatic) pausedLogin = null
        val result = CompletableDeferred<DirectPeer?>()
        pending = if (pair) null else result
        if (!automatic) state.value = LinkState.Connecting(LinkStage.SIGNAL)
        val profile = sessions.currentProfileId()
        val initial = sessions.sessionFlow.value
        attemptedLogin = profile to initial
        job = scope.launch {
            var iceRetries = 0
            val iceDelays = longArrayOf(350, 1_000)
            suspend fun connectOnce() = PluginPeer(context).use { plugin ->
                ensureActive()
                val previous = sessions.current()
                if (previous != initial || profile != sessions.currentProfileId() || profiles.isProfileGateLocked.value) {
                    throw IOException("profile")
                }
                val (binding, key) = if (pair) null to generateMlDsa65Key() else {
                    val encrypted = previous?.honoLink ?: throw IOException("identity")
                    sessions.restoreLink(previous.token, encrypted)
                }
                plugin.bind(automatic)
                ensureActive()
                if (sessions.currentProfileId() != profile || profiles.isProfileGateLocked.value || sessions.sessionFlow.value != previous) {
                    throw IOException("profile")
                }
                // 問い合わせを許可したログインだけが公開サービスに接続する。
                state.value = LinkState.Connecting(LinkStage.SIGNAL)
                val invitation = if (upgrade) requestUpgrade(requireNotNull(previous), key.publicKey.encoded()) else null
                ensureActive()
                val (signal, listener) = openSignal()
                val exchange = LinkExchange("honomitv", plugin, key, binding, signal, listener, state)
                var active: DirectPeer? = null
                try {
                    val established = withTimeout(if (pair && !upgrade) 300000L else 60000L) {
                        exchange.authenticate(invitation)
                        val serverKey = exchange.serverKey
                        val id = exchange.id
                        if (invitation != null && previous != null) {
                            exchange.sendSignal(JSONObject().put("type", "upgrade"))
                            exchange.receiveSignal("accepted")
                            signal.action("confirm", "connection_id" to id)
                            val bound = listener.receive("bound")
                            if (bound.getString("connection_id") != id) throw IOException("identity")
                            exchange.receiveSignal("enabled")
                            val route = JSONObject().put("key_alg", HONOLINK_KEY_ALG).put("peer_alg", HONOLINK_KEY_ALG)
                                .put("key", key.seed.encoded()).put("peer", serverKey)
                                .put("session", bound.getString("session"))
                            ensureActive()
                            if (sessions.currentProfileId() != profile || !sessions.isCurrent(previous)) throw IOException("profile")
                            sessions.save(previous.copy(honoLink = sessions.sealBinding(previous.token, route.toString())))
                            state.value = LinkState.Enabled
                            return@withTimeout null
                        }

                        val deviceName = context.honomiDeviceName()
                        val transcript = exchange.establish(deviceName, fastProbe = binding != null && iceRetries < iceDelays.size)
                        state.value = LinkState.Connecting(LinkStage.CHANNEL)
                        val channel = exchange.control
                        if (!channel.send(JSONObject().put("type", "hello").put("device_name", deviceName)
                            .put("capabilities", JSONArray().put("honolink")).toString())) {
                            throw IOException("api_failed")
                        }
                        suspend fun direct(type: String): JSONObject {
                            val frame = try {
                                withTimeout(15000) { JSONObject(channel.inbox.receive() as String) }
                            } catch (_: TimeoutCancellationException) {
                                throw IOException("api_failed")
                            } catch (_: IOException) {
                                throw IOException("api_failed")
                            }
                            if (frame.getString("type") != type) throw IOException("api_failed")
                            return frame
                        }
                        val host = direct("host")
                        if (previous != null) {
                            val mac = Mac.getInstance("HmacSHA256")
                            mac.init(SecretKeySpec(previous.token.substringBeforeLast('.').digest(), "HmacSHA256"))
                            if (mac.doFinal(transcript.toByteArray()).hex() != host.getString("proof")) throw IOException("identity")
                        } else if (host.getString("proof").isNotEmpty()) throw IOException("identity")
                        val route = if (binding == null) {
                            signal.action("confirm", "connection_id" to id)
                            channel.send(JSONObject().put("type", "approved").put("token", previous?.token).toString())
                            direct("approved")
                            val bound = listener.receive("bound")
                            if (bound.getString("connection_id") != id) throw IOException("identity")
                            JSONObject().put("key_alg", HONOLINK_KEY_ALG).put("peer_alg", HONOLINK_KEY_ALG)
                                .put("key", key.seed.encoded()).put("peer", serverKey).put("session", bound.getString("session"))
                        } else {
                            channel.send(JSONObject().put("type", "resume").put("token", previous!!.token).toString())
                            binding
                        }
                        val login = direct("connected")
                        val token = login.getString("token")
                        if (previous != null && token != previous.token) throw IOException("identity")
                        val virtualHost = "https://${serverKey.digest().hex().take(24)}.honolink.invalid"
                        val session = if (binding != null) requireNotNull(previous) else HonomiSession(
                            previous?.origin ?: "$virtualHost:7000", token, login.getInt("user_id"),
                            login.getString("user_name"), sessions.sealBinding(token, route.toString()))
                        ensureActive()
                        if (sessions.currentProfileId() != profile || sessions.current() != previous) throw IOException("profile")
                        active = DirectPeer(session, plugin)
                        HonoLinkRoute.active.value = active
                        if (previous == null) {
                            coordinator.updateHonomiBackendConfig(profile, false, virtualHost, "7000")
                        }
                        if (sessions.currentProfileId() != profile) throw IOException("profile")
                        if (binding == null) {
                            sessions.save(session)
                            settings.setHonomiSessionExpired(false)
                        }
                        state.value = LinkState.Connected
                        result.complete(active)
                        session
                    }
                    signal.close(1000, null)
                    if (established == null) return@use
                    plugin.connected()
                    val watchLogin = launch {
                        sessions.sessionFlow.first { it != established }
                        plugin.disconnected.complete(Unit)
                    }
                    // 次のネットワークでは宅内経路を優先し直す。
                    val manager = context.getSystemService(ConnectivityManager::class.java)
                    val network = manager.activeNetwork
                    val callback = object : ConnectivityManager.NetworkCallback() {
                        override fun onAvailable(current: Network) {
                            if (current != network) plugin.disconnected.complete(Unit)
                        }
                        override fun onLost(lost: Network) {
                            if (lost == network) plugin.disconnected.complete(Unit)
                        }
                    }
                    manager.registerDefaultNetworkCallback(callback)
                    try {
                        plugin.disconnected.await()
                    } finally {
                        manager.unregisterNetworkCallback(callback)
                        watchLogin.cancel()
                    }
                    state.value = LinkState.Idle
                } finally {
                    active?.let {
                        // Drop the completed flight before observers see the peer go away.
                        synchronized(this@HonoLinkClient) {
                            if (job == coroutineContext.job) {
                                job = null
                                pending = null
                            }
                            HonoLinkRoute.active.compareAndSet(it, null)
                        }
                        it.close()
                    }
                    exchange.close()
                }
            }
            try {
                // Retry policy is scoped per failure stage so ICE/offline failures surface promptly.
                var signalRetries = 0
                var offlineRetries = 0
                while (true) {
                    try {
                        connectOnce()
                        break
                    } catch (error: Exception) {
                        ensureActive()
                        val reason = when {
                            error is TimeoutCancellationException -> "timeout"
                            error is IOException -> error.message.orEmpty()
                            else -> ""
                        }
                        if (pair || result.isCompleted || (!automatic && reason != "ice_failed") ||
                            initial != sessions.sessionFlow.value || profiles.isProfileGateLocked.value) throw error
                        // connectOnce has disposed the previous PeerConnection. A new offer
                        // gathers fresh UDP sockets on both peers, not just new ICE credentials.
                        val wait = when (reason) {
                            "ice_failed" -> iceDelays.getOrNull(iceRetries++)
                            "signal_unreachable", "disconnected" -> longArrayOf(1_000, 3_000).getOrNull(signalRetries++)
                            "offline" -> if (offlineRetries++ == 0) 2_000L else null
                            else -> null
                        } ?: throw error
                        delay(wait)
                    }
                }
            } catch (_: TimeoutCancellationException) {
                state.value = LinkState.Failed("timeout")
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (error: Exception) {
                state.value = LinkState.Failed(error.message.orEmpty())
            } finally {
                synchronized(this@HonoLinkClient) {
                    if (pending === result) pending = null
                }
                result.complete(null)
            }
        }
    }
}
