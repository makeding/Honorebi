package com.beeregg2001.komorebi.data.remote

import android.content.Context
import android.util.Base64
import dagger.hilt.android.qualifiers.ApplicationContext
import com.beeregg2001.komorebi.data.SettingsRepository
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinAuthHeader
import com.beeregg2001.komorebi.data.api.jellyfin.toServerConfig
import com.beeregg2001.komorebi.data.network.HeaderProfileBackend
import com.beeregg2001.komorebi.data.network.HeaderProfileBackends
import com.beeregg2001.komorebi.data.profile.ProfileRepository
import com.google.gson.JsonParser
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Named
import javax.inject.Singleton

sealed interface JellyfinRemoteCommand {
    data class Open(val itemIds: List<String>, val command: String, val startIndex: Int, val positionMs: Long) : JellyfinRemoteCommand
    data class Transport(val command: String, val positionMs: Long? = null) : JellyfinRemoteCommand
    data class General(val command: String, val argument: String? = null) : JellyfinRemoteCommand
    data class Message(val title: String, val text: String, val timeoutMs: Long?) : JellyfinRemoteCommand
}

@Singleton
class JellyfinRemoteControlClient @Inject constructor(
    private val settings: SettingsRepository,
    @ApplicationContext private val context: Context,
    @Named("access") client: OkHttpClient,
    private val profileRepository: ProfileRepository,
) {
    private val socketClient = client.newBuilder().pingInterval(30, TimeUnit.SECONDS).build()
    private val commandsMutable = MutableSharedFlow<JellyfinRemoteCommand>(extraBufferCapacity = 64)
    val commands = commandsMutable.asSharedFlow()
    private val connectionsMutable = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val connections = connectionsMutable.asSharedFlow()
    private val startLock = Any()
    @Volatile
    private var connectionJob: Job? = null

    fun start(scope: CoroutineScope): Job = synchronized(startLock) {
        val existing = connectionJob
        if (existing?.isActive == true) return existing
        val launched = scope.launch(Dispatchers.IO) {
        combine(
            settings.jellyfinSettings,
            settings.cloudflareAccessConfiguration,
            profileRepository.isProfileGateLocked,
        ) { snapshot, network, isLocked ->
            Triple(snapshot, network, isLocked)
        }
            .distinctUntilChanged()
            .collectLatest { (snapshot, _, isLocked) ->
            if (isLocked) return@collectLatest
            val config = snapshot.toServerConfig()
            if (!config.isReady) return@collectLatest
            while (currentCoroutineContext().isActive) {
                val base = config.normalizedUrl.toHttpUrl()
                val completed = CompletableDeferred<Unit>()
                val keepAlivePeriod = MutableStateFlow(30_000L)
                var registration: Job? = null
                val request = Request.Builder().url(base.newBuilder().addPathSegment("socket").build())
                    .tag(HeaderProfileBackend::class.java, HeaderProfileBackend(HeaderProfileBackends.JELLYFIN))
                    .header(JellyfinAuthHeader.HEADER_NAME, JellyfinAuthHeader.build(config))
                    .build()
                val socket = socketClient.newWebSocket(request, object : WebSocketListener() {
                    override fun onOpen(webSocket: WebSocket, response: Response) {
                        registration = launch(Dispatchers.IO) {
                            val icon = context.assets.open("honorebi-outline.svg").use { it.readBytes() }
                            val caps = JsonParser.parseString("""{"PlayableMediaTypes":["Audio","Video"],"SupportsMediaControl":true,"SupportedCommands":["VolumeUp","VolumeDown","ToggleMute","Mute","Unmute","SetVolume","DisplayMessage"]}""").asJsonObject.apply {
                                addProperty("IconUrl", "data:image/svg+xml;base64,${Base64.encodeToString(icon, Base64.NO_WRAP)}")
                            }.toString()
                            val post = Request.Builder()
                                .url(base.newBuilder().addPathSegments("Sessions/Capabilities/Full").build())
                                .tag(HeaderProfileBackend::class.java, HeaderProfileBackend(HeaderProfileBackends.JELLYFIN))
                                .header(JellyfinAuthHeader.HEADER_NAME, JellyfinAuthHeader.build(config))
                                .post(caps.toRequestBody("application/json".toMediaType())).build()
                            try {
                                socketClient.newCall(post).execute().use { check(it.isSuccessful) }
                                connectionsMutable.tryEmit(Unit)
                                keepAlivePeriod.collectLatest { period ->
                                    while (currentCoroutineContext().isActive && !completed.isCompleted) {
                                        delay(period)
                                        webSocket.send("""{"MessageType":"KeepAlive","Data":30}""")
                                    }
                                }
                            } catch (cancelled: CancellationException) {
                                throw cancelled
                            } catch (_: Exception) {
                                completed.complete(Unit)
                            }
                        }
                    }
                    override fun onMessage(webSocket: WebSocket, text: String) {
                        val message = JsonParser.parseString(text).asJsonObject
                        val type = message.get("MessageType")?.asString
                        if (type == "ForceKeepAlive") {
                            keepAlivePeriod.value = (message.get("Data").asLong * 500L).coerceAtLeast(1_000L)
                            webSocket.send("""{"MessageType":"KeepAlive","Data":30}""")
                            return
                        }
                        val data = message.get("Data")?.takeIf { it.isJsonObject }?.asJsonObject ?: return
                        when (type) {
                            "Play" -> commandsMutable.tryEmit(JellyfinRemoteCommand.Open(
                                data.getAsJsonArray("ItemIds").map { it.asString },
                                data.get("PlayCommand")?.asString ?: "PlayNow",
                                data.get("StartIndex")?.takeUnless { it.isJsonNull }?.asInt ?: 0,
                                (data.get("StartPositionTicks")?.takeUnless { it.isJsonNull }?.asLong ?: 0L) / 10_000L,
                            ))
                            "Playstate", "PlayState" -> commandsMutable.tryEmit(JellyfinRemoteCommand.Transport(
                                data.get("Command").asString,
                                data.get("SeekPositionTicks")?.takeUnless { it.isJsonNull }?.asLong?.div(10_000L),
                            ))
                            "GeneralCommand" -> {
                                val name = data.get("Name").asString
                                val args = data.getAsJsonObject("Arguments")
                                if (name == "DisplayMessage") {
                                    commandsMutable.tryEmit(JellyfinRemoteCommand.Message(
                                        args?.get("Header")?.takeUnless { it.isJsonNull }?.asString.orEmpty(),
                                        args?.get("Text")?.takeUnless { it.isJsonNull }?.asString.orEmpty(),
                                        args?.get("TimeoutMs")?.takeUnless { it.isJsonNull }?.asString?.toLongOrNull(),
                                    ))
                                } else {
                                    commandsMutable.tryEmit(JellyfinRemoteCommand.General(name, args?.get("Volume")?.asString))
                                }
                            }
                        }
                    }
                    override fun onClosing(webSocket: WebSocket, code: Int, reason: String) { webSocket.close(code, reason) }
                    override fun onClosed(webSocket: WebSocket, code: Int, reason: String) { completed.complete(Unit) }
                    override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) { completed.complete(Unit) }
                })
                try { completed.await() } finally { registration?.cancel(); socket.cancel() }
                withContext(Dispatchers.IO) { delay(3_000) }
            }
        }
        }
        connectionJob = launched
        launched
    }
    }
}
