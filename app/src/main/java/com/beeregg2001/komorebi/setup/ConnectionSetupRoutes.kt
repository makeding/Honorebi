package com.beeregg2001.komorebi.setup

import com.beeregg2001.komorebi.data.ConnectionSettingsSnapshot
import com.beeregg2001.komorebi.data.ConnectionSourcePolicy
import com.beeregg2001.komorebi.util.SharedGson
import com.google.gson.GsonBuilder
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.call
import io.ktor.server.request.receiveText
import io.ktor.server.response.respondBytes
import io.ktor.server.response.respondText
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.cancel
import kotlinx.coroutines.sync.withLock
import io.ktor.server.application.ApplicationCall

internal suspend fun ApplicationCall.setupExpired() {
    response.headers.append("Cache-Control", "no-store")
    respondText("""{"code":"SETUP_EXPIRED","message":"テレビで「スマホで設定」を開き直し、表示されたQRコードからこのページを開いてください。"}""",
        ContentType.Application.Json, HttpStatusCode.Unauthorized)
}

internal suspend fun ApplicationCall.setupFailure(error: Exception, code: String = "SAVE_FAILED") {
    if (error is CancellationException) throw error
    if (error is SetupExpiredException) { setupExpired(); return }
    val invalid = error is IllegalArgumentException || error is com.google.gson.JsonParseException || error is NullPointerException
    val message = if (error is IllegalArgumentException && error !is com.google.gson.JsonParseException)
        error.message ?: "入力内容を確認してください。"
        else if (invalid) "入力内容を確認して再送信してください。"
        else error.message?.takeIf { it.matches(Regex(".*\\(HTTP [0-9]{3}\\).*")) }
            ?: "テレビに設定を反映できませんでした。接続を確認して再試行してください。"
    respondText(SharedGson.instance.toJson(mapOf("code" to if (invalid) "INVALID_CONNECTION" else code, "message" to message)),
        ContentType.Application.Json, if (invalid) HttpStatusCode.BadRequest else HttpStatusCode.InternalServerError)
}


// A QR session grants access only while its TV setup surface is open.
class ConnectionSetupSession(
    val token: String = newSetupSecret(), val source: String? = null,
) {
    internal var jellyfinQuickConnect: com.beeregg2001.komorebi.viewmodel.SettingsViewModel.JellyfinQuickConnect? = null
    @Volatile private var open = true
    private val operations = kotlinx.coroutines.sync.Mutex()
    internal val scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.IO)
    fun revoke() { open = false; scope.cancel() }
    fun accepts(candidate: String?): Boolean = open && candidate != null &&
        java.security.MessageDigest.isEqual(token.toByteArray(), candidate.toByteArray())
    suspend fun <T> authorized(candidate: String?, action: suspend () -> T): T = operations.withLock {
        if (!accepts(candidate)) throw SetupExpiredException()
        action()
    }
}
private fun newSetupSecret(): String = java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(
    ByteArray(32).also { java.security.SecureRandom().nextBytes(it) })
class SetupExpiredException : IllegalStateException()

data class ConnectionSetupUiState(val session: ConnectionSetupSession? = null, val error: String? = null)

@androidx.annotation.Keep
data class SmbConnectionTestRequest(
    val id: String = "",
    val ip: String = "",
    val port: String = "445",
    val user: String = "",
    val password: String? = null,
)

@androidx.annotation.Keep
data class SmbConnectionTestResult(
    val ok: Boolean,
    val itemCount: Int? = null,
    val code: String? = null,
    val message: String,
)

@androidx.annotation.Keep
data class JellyfinConnectionTestRequest(
    val url: String = "",
    val username: String = "",
    val password: String? = null,
    val apiToken: String? = null,
)

@androidx.annotation.Keep
data class JellyfinConnectionTestResult(
    val ok: Boolean,
    val username: String? = null,
    val code: String? = null,
    val message: String,
)

@androidx.annotation.Keep
data class JellyfinLoginRequest(
    val url: String = "",
    val username: String = "",
    val password: String? = null,
    val cloudflareAccess: com.beeregg2001.komorebi.data.ConnectionAccessSettings? = null,
)

fun Route.connectionSetupRoutes(
    session: () -> ConnectionSetupSession?,
    read: suspend () -> ConnectionSettingsSnapshot,
    save: suspend (ConnectionSettingsSnapshot) -> ConnectionSettingsSnapshot,
    readAsset: (String) -> ByteArray,
    testSmb: suspend (SmbConnectionTestRequest) -> SmbConnectionTestResult = {
        SmbConnectionTestResult(ok = false, code = "UNSUPPORTED", message = "SMB 接続テストに対応していません。")
    },
    testJellyfin: suspend (JellyfinConnectionTestRequest) -> JellyfinConnectionTestResult = {
        JellyfinConnectionTestResult(ok = false, code = "UNSUPPORTED", message = "Jellyfin 接続テストに対応していません。")
    },
    loginJellyfin: suspend (JellyfinLoginRequest) -> com.beeregg2001.komorebi.data.ConnectionJellyfinSettings = {
        throw IllegalStateException("Jellyfin ログインに対応していません。")
    },
    logoutJellyfin: suspend () -> com.beeregg2001.komorebi.data.ConnectionJellyfinSettings = {
        com.beeregg2001.komorebi.data.ConnectionJellyfinSettings()
    },
    startJellyfinQuick: suspend (JellyfinLoginRequest) -> com.beeregg2001.komorebi.viewmodel.SettingsViewModel.JellyfinQuickConnect = { error("Quick Connect is unavailable") },
    pollJellyfinQuick: suspend (com.beeregg2001.komorebi.viewmodel.SettingsViewModel.JellyfinQuickConnect) -> Boolean = { error("Quick Connect is unavailable") },
) {
    val gson = GsonBuilder().serializeNulls().create()
    get("/connections") {
        call.response.headers.append("Cache-Control", "no-store")
        call.response.headers.append("Referrer-Policy", "no-referrer")
        call.respondBytes(readAsset("connection-setup/index.html"), ContentType.Text.Html)
    }
    get("/connections/") {
        call.response.headers.append("Cache-Control", "no-store")
        call.response.headers.append("Referrer-Policy", "no-referrer")
        call.respondBytes(readAsset("connection-setup/index.html"), ContentType.Text.Html)
    }
    get("/connections/assets/{file}") {
        val file = call.parameters["file"].orEmpty()
        if (!file.matches(Regex("[A-Za-z0-9_.-]+\\.(js|css|png|svg|webp)"))) {
            call.respondText("Not found", status = HttpStatusCode.NotFound)
            return@get
        }
        val type = when (file.substringAfterLast('.')) {
            "js" -> ContentType.Application.JavaScript
            "css" -> ContentType.Text.CSS
            "png" -> ContentType.Image.PNG
            "svg" -> ContentType.Image.SVG
            else -> ContentType("image", "webp")
        }
        try { call.respondBytes(readAsset("connection-setup/assets/$file"), type) }
        catch (_: java.io.FileNotFoundException) { call.respondText("Not found", status = HttpStatusCode.NotFound) }
    }
    get("/api/connections") {
        val current = session()
        call.response.headers.append("Cache-Control", "no-store")
        if (current == null) { call.setupExpired(); return@get }
        try {
            val snapshot = current.authorized(call.request.headers["X-Setup-Token"]) { read() }
            call.respondText(gson.toJson(snapshot), ContentType.Application.Json)
        } catch (error: Exception) { call.setupFailure(error) }
    }
    get("/api/connections/discovery/{type}") {
        val current = session()
        if (current == null) { call.setupExpired(); return@get }
        try {
            if (!current.accepts(call.request.headers["X-Setup-Token"])) throw SetupExpiredException()
            val type = call.parameters["type"]
            require(type == "JELLYFIN" || type == "HONOMITV")
            call.respondText(gson.toJson(discoverServers(type)), ContentType.Application.Json)
        } catch (error: Exception) { call.setupFailure(error, code = "DISCOVERY_FAILED") }
    }
    post("/api/connections") {
        val current = session()
        call.response.headers.append("Cache-Control", "no-store")
        if (current == null) { call.setupExpired(); return@post }
        try {
            val saved = current.authorized(call.request.headers["X-Setup-Token"]) {
                val body = call.receiveText()
                require(body.length <= 65536) { "入力内容が長すぎます。" }
                val payload = requireNotNull(gson.fromJson(body, ConnectionSettingsSnapshot::class.java)) {
                    "入力内容を確認してください。"
                }
                save(payload)
            }
            call.respondText(gson.toJson(saved), ContentType.Application.Json)
        } catch (error: Exception) { call.setupFailure(error) }
    }
    post("/api/connections/smb/test") {
        val current = session()
        call.response.headers.append("Cache-Control", "no-store")
        if (current == null) { call.setupExpired(); return@post }
        try {
            if (!current.accepts(call.request.headers["X-Setup-Token"])) throw SetupExpiredException()
            val body = call.receiveText()
            require(body.length <= 8192) { "入力内容が長すぎます。" }
            val payload = requireNotNull(gson.fromJson(body, SmbConnectionTestRequest::class.java)) {
                "入力内容を確認してください。"
            }
            val ip = payload.ip.trim()
            require(ip.isNotEmpty() && ip.none(Char::isWhitespace)) {
                "SMB サーバーのアドレスを入力してください。"
            }
            val port = payload.port.trim().ifEmpty { "445" }
            require(port.toIntOrNull() in 1..65535) {
                "ポート番号は 1〜65535 で入力してください。"
            }
            val result = testSmb(payload.copy(ip = ip, port = port))
            call.respondText(gson.toJson(result), ContentType.Application.Json)
        } catch (error: Exception) { call.setupFailure(error, code = "SMB_TEST_FAILED") }
    }
    post("/api/connections/jellyfin/test") {
        val current = session()
        call.response.headers.append("Cache-Control", "no-store")
        if (current == null) { call.setupExpired(); return@post }
        try {
            if (!current.accepts(call.request.headers["X-Setup-Token"])) throw SetupExpiredException()
            val body = call.receiveText()
            require(body.length <= 8192) { "入力内容が長すぎます。" }
            val payload = requireNotNull(gson.fromJson(body, JellyfinConnectionTestRequest::class.java)) {
                "入力内容を確認してください。"
            }
            val normalizedUrl = ConnectionSourcePolicy.normalizeJellyfinUrl(payload.url)
            require(normalizedUrl.isNotBlank()) {
                "Jellyfin サーバーの URL を正しく入力してください（例: http://192.168.1.10:8096）。"
            }
            val result = testJellyfin(payload.copy(url = normalizedUrl))
            call.respondText(gson.toJson(result), ContentType.Application.Json)
        } catch (error: Exception) { call.setupFailure(error, code = "JELLYFIN_TEST_FAILED") }
    }
    post("/api/connections/jellyfin/login") {
        val current = session()
        call.response.headers.append("Cache-Control", "no-store")
        if (current == null) { call.setupExpired(); return@post }
        try {
            val saved = current.authorized(call.request.headers["X-Setup-Token"]) {
                val body = call.receiveText()
                require(body.length <= 8192) { "入力内容が長すぎます。" }
                val payload = requireNotNull(gson.fromJson(body, JellyfinLoginRequest::class.java)) {
                    "入力内容を確認してください。"
                }
                val normalizedUrl = ConnectionSourcePolicy.normalizeJellyfinUrl(payload.url)
                require(normalizedUrl.isNotBlank()) {
                    "Jellyfin サーバーの URL を正しく入力してください（例: http://192.168.1.10:8096）。"
                }
                val username = payload.username.trim()
                require(username.isNotBlank()) {
                    "ユーザー名を入力してください。"
                }
                loginJellyfin(payload.copy(url = normalizedUrl, username = username))
            }
            call.respondText(gson.toJson(saved), ContentType.Application.Json)
        } catch (error: Exception) { call.setupFailure(error, code = "JELLYFIN_LOGIN_FAILED") }
    }
    post("/api/connections/jellyfin/quick-connect") {
        val current = session()
        if (current == null) { call.setupExpired(); return@post }
        try {
            val code = current.authorized(call.request.headers["X-Setup-Token"]) {
                val payload = gson.fromJson(call.receiveText(), JellyfinLoginRequest::class.java)
                val quick = startJellyfinQuick(payload)
                current.jellyfinQuickConnect = quick
                quick.code
            }
            call.respondText(gson.toJson(mapOf("code" to code)), ContentType.Application.Json)
        } catch (error: Exception) {
            if (error is CancellationException) throw error
            call.setupFailure(if (error is SetupExpiredException) error else IllegalArgumentException(error.message, error), "JELLYFIN_QUICK_CONNECT_FAILED")
        }
    }
    get("/api/connections/jellyfin/quick-connect") {
        val current = session()
        if (current == null) { call.setupExpired(); return@get }
        try {
            val connected = current.authorized(call.request.headers["X-Setup-Token"]) {
                val quick = requireNotNull(current.jellyfinQuickConnect)
                val done = pollJellyfinQuick(quick)
                if (done) current.jellyfinQuickConnect = null
                done
            }
            call.respondText(gson.toJson(mapOf("connected" to connected)), ContentType.Application.Json)
        } catch (error: Exception) {
            if (error is CancellationException) throw error
            call.setupFailure(if (error is SetupExpiredException) error else IllegalArgumentException(error.message, error), "JELLYFIN_QUICK_CONNECT_FAILED")
        }
    }
    post("/api/connections/jellyfin/logout") {
        val current = session()
        call.response.headers.append("Cache-Control", "no-store")
        if (current == null) { call.setupExpired(); return@post }
        try {
            val saved = current.authorized(call.request.headers["X-Setup-Token"]) {
                logoutJellyfin()
            }
            call.respondText(gson.toJson(saved), ContentType.Application.Json)
        } catch (error: Exception) { call.setupFailure(error, code = "JELLYFIN_LOGOUT_FAILED") }
    }
}
