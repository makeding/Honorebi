package moe.huggy.honorebi.data.honolink

import com.beeregg2001.komorebi.data.auth.HonomiSession
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import android.os.ParcelFileDescriptor
import moe.huggy.honolink.ipc.FrameSocket
import okhttp3.*
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okio.Buffer
import okio.ByteString
import okio.Source
import okio.Timeout
import okio.buffer
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.atomic.AtomicBoolean

internal class LinkChannel(fd: ParcelFileDescriptor, private val disconnect: CompletableDeferred<Unit>?) {
    private val socket = FrameSocket(fd)
    private val closed = AtomicBoolean()
    val opened = CompletableDeferred<Unit>()
    val offer = CompletableDeferred<String>()
    val inbox = Channel<Any>(Channel.UNLIMITED)

    init {
        CoroutineScope(Dispatchers.IO).launch {
            try {
                while (isActive) {
                    val frame = socket.read()
                    when (frame.type) {
                        FrameSocket.SDP -> offer.complete(frame.data.decodeToString())
                        FrameSocket.OPEN -> opened.complete(Unit)
                        FrameSocket.TEXT -> inbox.trySend(frame.data.decodeToString())
                        FrameSocket.BINARY -> inbox.trySend(frame.data)
                    }
                }
            } catch (_: IOException) {
                // Closing either end of the socket terminates this DataChannel.
            } finally {
                close()
            }
        }
    }

    fun answer(sdp: String) = socket.write(FrameSocket.SDP, sdp.toByteArray())

    fun send(text: String) = send(text.toByteArray(), false)

    fun send(bytes: ByteArray, binary: Boolean): Boolean = try {
        socket.write(if (binary) FrameSocket.BINARY else FrameSocket.TEXT, bytes)
        true
    } catch (_: IOException) {
        false
    }

    fun close() {
        if (!closed.compareAndSet(false, true)) return
        offer.completeExceptionally(IOException("ice_failed"))
        opened.completeExceptionally(IOException(if (disconnect != null) "ice_failed" else "Channel closed"))
        inbox.close(IOException("Channel closed"))
        disconnect?.complete(Unit)
        socket.close()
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

internal class DirectPeer(override val session: HonomiSession, connection: PluginPeer) : DirectTransport(connection), LinkPeer

internal open class DirectTransport(private val connection: PluginPeer) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val channels = mutableSetOf<LinkChannel>()
    private var closed = false

    @Synchronized private fun open(label: String): LinkChannel {
        if (closed) throw IOException("HonoLink disconnected")
        return connection.open(label).also { channels.add(it) }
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
