package moe.huggy.honorebi.data.honolink

import com.beeregg2001.komorebi.data.auth.HonomiSession
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.flow.StateFlow
import okhttp3.Interceptor
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener

enum class LinkStage { SIGNAL, HANDSHAKE, ICE, CHANNEL }

sealed interface LinkState {
    data object Idle : LinkState
    data class Connecting(val stage: LinkStage = LinkStage.SIGNAL) : LinkState
    data class Pin(val value: String) : LinkState
    data class Verify(val server: String, val code: String) : LinkState
    data object Pending : LinkState
    data object Enabled : LinkState
    data object Connected : LinkState
    data class Failed(val reason: String) : LinkState
}

internal interface LinkPeer {
    val session: HonomiSession
    fun request(chain: Interceptor.Chain): Response
    fun socket(request: Request, listener: WebSocketListener): WebSocket
}

internal interface HonomiConnector {
    val state: StateFlow<LinkState>
    fun start(pair: Boolean, automatic: Boolean = false, upgrade: Boolean = false)
    fun connectAutomatically(session: HonomiSession): Deferred<LinkPeer?>?
    fun disconnect()
    fun confirm()
}

internal interface JellyfinConnector {
    val state: StateFlow<LinkState>
    fun start(pair: Boolean, automatic: Boolean = false): Deferred<*>
    fun request(chain: Interceptor.Chain): Response
    suspend fun forget(): Boolean
    fun disconnect()
    fun confirm()
}

