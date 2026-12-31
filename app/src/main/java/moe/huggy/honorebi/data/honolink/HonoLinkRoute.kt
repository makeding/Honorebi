package moe.huggy.honorebi.data.honolink

import com.beeregg2001.komorebi.data.auth.HonomiSession
import com.beeregg2001.komorebi.data.auth.HonomiSessionStore
import com.beeregg2001.komorebi.data.network.HeaderProfileBackend
import com.beeregg2001.komorebi.data.network.HeaderProfileBackends
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import okhttp3.*
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okio.Buffer
import okio.ByteString
import okio.Source
import okio.Timeout
import okio.buffer
import org.json.JSONObject
import livekit.org.webrtc.DataChannel
import livekit.org.webrtc.PeerConnection
import java.io.IOException
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.nio.ByteBuffer
import java.util.concurrent.TimeUnit

/** Route just this login's HonomiTV origin. Never resolve a virtual remote-only address. */
internal object HonoLinkRoute : Interceptor {
    val active = MutableStateFlow<DirectPeer?>(null)
    private var sessions: dagger.Lazy<HonomiSessionStore>? = null
    private lateinit var client: dagger.Lazy<HonoLinkClient>
    private lateinit var jellyfin: dagger.Lazy<JellyfinHonoLink>

    fun install(store: dagger.Lazy<HonomiSessionStore>, connector: dagger.Lazy<HonoLinkClient>, jellyfinConnector: dagger.Lazy<JellyfinHonoLink>) {
        sessions = store
        client = connector
        jellyfin = jellyfinConnector
    }

    fun onWake() {
        val session = sessions?.get()?.sessionFlow?.value ?: return
        if (session.honoLink != null && session.origin.endsWith(".honolink.invalid:7000")) {
            client.get().connectAutomatically(session)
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
            return jellyfin.get().request(chain)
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
        if (!remoteOnly) {
            val attempt = Attempt()
            try {
                val direct = request.newBuilder().tag(Attempt::class.java, attempt).build()
                val timeout = chain.connectTimeoutMillis()
                return chain.withConnectTimeout(if (timeout in 1..3000) timeout else 3000, TimeUnit.MILLISECONDS).proceed(direct)
            } catch (failure: IOException) {
                if (attempt.connected || !unavailable(failure) || chain.call().isCanceled()) throw failure
            }
        }
        if (chain.call().isCanceled() || url.encodedPath == "/api/users/me/sessions/current") throw IOException("HonoLink disconnected")
        val connected = runBlocking {
            val pending = client.get().connectAutomatically(session) ?: return@runBlocking null
            while (!pending.isCompleted && !chain.call().isCanceled()) delay(100)
            if (chain.call().isCanceled()) null else pending.await()
        } ?: throw IOException("HonoLink unavailable")
        if (connected.session.token != session.token || connected.session.origin != origin) throw IOException("HonoLink login changed")
        return connected.request(chain)
    }
}

internal class LinkChannel(
    private val dc: DataChannel,
    private val onClosed: (() -> Unit)? = null,
) : DataChannel.Observer {
    val opened = CompletableDeferred<Unit>()
    val inbox = Channel<Any>(Channel.UNLIMITED)
    private val closed = java.util.concurrent.atomic.AtomicBoolean()

    init {
        dc.registerObserver(this)
        onStateChange()
    }

    override fun onStateChange() {
        when (dc.state()) {
            DataChannel.State.OPEN -> opened.complete(Unit)
            DataChannel.State.CLOSING, DataChannel.State.CLOSED -> {
                opened.completeExceptionally(IOException("Channel closed"))
                inbox.close(IOException("Channel closed"))
                onClosed?.invoke()
            }
            else -> Unit
        }
    }

    override fun onBufferedAmountChange(previousAmount: Long) = Unit

    override fun onMessage(buffer: DataChannel.Buffer) {
        val bytes = ByteArray(buffer.data.remaining())
        buffer.data.get(bytes)
        inbox.trySend(if (buffer.binary) bytes else bytes.toString(Charsets.UTF_8))
    }

    fun send(text: String) = send(text.toByteArray(), false)

    @Synchronized
    fun send(bytes: ByteArray, binary: Boolean): Boolean =
        !closed.get() && dc.send(DataChannel.Buffer(ByteBuffer.wrap(bytes), binary))

    @Synchronized
    fun close() {
        if (!closed.compareAndSet(false, true)) return
        dc.unregisterObserver()
        dc.close()
        dc.dispose()
        inbox.close(IOException("Channel closed"))
        opened.completeExceptionally(IOException("Channel closed"))
    }
}

private fun Request.metadata(): String {
    val allowed = setOf("range", "if-range", "if-modified-since", "if-none-match", "content-type", "accept", "last-event-id")
    val selected = JSONObject()
    for ((key, value) in headers) if (key.lowercase() in allowed) selected.put(key.lowercase(), value)
    body?.contentType()?.let { selected.put("content-type", it.toString()) }
    return JSONObject().put("method", method).put("headers", selected)
        .put("path", url.encodedPath + (url.encodedQuery?.let { "?$it" } ?: "")).toString()
}

internal class DirectPeer(val session: HonomiSession, connection: PeerConnection) : DirectTransport(connection)

internal open class DirectTransport(private val connection: PeerConnection) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val channels = mutableSetOf<LinkChannel>()
    private var closed = false

    @Synchronized private fun open(label: String): LinkChannel {
        if (closed) throw IOException("HonoLink disconnected")
        return LinkChannel(connection.createDataChannel(label, DataChannel.Init())).also { channels.add(it) }
    }

    @Synchronized private fun release(stream: LinkChannel) {
        channels.remove(stream)
        stream.close()
    }

    @Synchronized fun close() {
        closed = true
        scope.cancel()
        channels.forEach { it.close() }
        channels.clear()
    }

    fun request(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val stream = open("http")
        fun <T> waitFor(block: suspend () -> T): T = runBlocking {
            val timeout = chain.readTimeoutMillis()
            val start = android.os.SystemClock.elapsedRealtime()
            while (true) {
                if (chain.call().isCanceled()) throw IOException("Canceled")
                if (timeout > 0 && android.os.SystemClock.elapsedRealtime() - start >= timeout) {
                    throw java.net.SocketTimeoutException("HonoLink")
                }
                val result = withTimeoutOrNull(250) { block() }
                if (result != null) return@runBlocking result
            }
            @Suppress("UNREACHABLE_CODE") throw IOException()
        }
        try {
            waitFor { stream.opened.await() }
            if (!stream.send(request.metadata())) throw IOException("Request closed")
            request.body?.let { body ->
                val bytes = Buffer()
                body.writeTo(bytes)
                while (bytes.size > 0) {
                    if (!stream.send(bytes.readByteArray(minOf(16384L, bytes.size)), true)) throw IOException("Upload closed")
                }
            }
            if (!stream.send("end")) throw IOException("Request closed")
            val meta = JSONObject(waitFor { stream.inbox.receive() } as String)
            val headers = meta.getJSONObject("headers")
            val response = Response.Builder().request(request).protocol(Protocol.HTTP_1_1)
                .code(meta.getInt("status")).message("")
            for (key in headers.keys()) response.header(key, headers.getString(key))
            val source = object : Source {
                private val pending = Buffer()
                private var consumed = 0L
                private var eof = false
                override fun read(sink: Buffer, byteCount: Long): Long {
                    if (byteCount == 0L) return 0
                    if (eof) return -1
                    if (pending.size == 0L) {
                        val next = waitFor { stream.inbox.receive() }
                        if (next == "end") {
                            eof = true
                            close()
                            return -1
                        }
                        pending.write(next as ByteArray)
                    }
                    val count = pending.read(sink, byteCount)
                    consumed += count
                    if (consumed >= 65536) {
                        consumed -= 65536
                        stream.send("ack")
                    }
                    return count
                }
                override fun timeout() = Timeout.NONE
                override fun close() = release(stream)
            }.buffer()
            return response.body(object : ResponseBody() {
                override fun contentLength() = headers.optLong("content-length", -1)
                override fun contentType() = headers.optString("content-type").toMediaTypeOrNull()
                override fun source() = source
            }).build()
        } catch (error: Throwable) {
            release(stream)
            throw error
        }
    }

    fun socket(request: Request, listener: WebSocketListener): WebSocket {
        val stream = open("ws")
        val socket = object : WebSocket {
            override fun request() = request
            override fun queueSize() = 0L
            override fun send(text: String) = stream.send(text)
            override fun send(bytes: ByteString) = false
            override fun close(code: Int, reason: String?): Boolean {
                cancel()
                return true
            }
            override fun cancel() = release(stream)
        }
        scope.launch {
            try {
                stream.opened.await()
                stream.send(request.metadata())
                for (message in stream.inbox) {
                    val text = message as String
                    when {
                        text == "open" -> listener.onOpen(socket, Response.Builder().request(request)
                            .protocol(Protocol.HTTP_1_1).code(101).message("Switching Protocols").build())
                        text.startsWith("close:") -> {
                            val code = text.removePrefix("close:").toInt()
                            listener.onClosing(socket, code, "")
                            listener.onClosed(socket, code, "")
                            break
                        }
                        else -> listener.onMessage(socket, text)
                    }
                }
            } catch (error: IOException) {
                listener.onFailure(socket, error, null)
            } finally {
                socket.cancel()
            }
        }
        return socket
    }
}
