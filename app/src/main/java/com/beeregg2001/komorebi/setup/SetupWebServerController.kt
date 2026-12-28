package com.beeregg2001.komorebi.setup

import android.content.Context
import android.util.Log
import androidx.core.content.ContextCompat
import com.beeregg2001.komorebi.R
import com.beeregg2001.komorebi.data.ConnectionAccountSettings
import com.beeregg2001.komorebi.data.ConnectionJellyfinSettings
import com.beeregg2001.komorebi.data.ConnectionSettingsSnapshot
import com.beeregg2001.komorebi.data.ConnectionSourcePolicy
import com.beeregg2001.komorebi.data.SettingsRepository
import com.beeregg2001.komorebi.data.auth.HonomiSession
import com.beeregg2001.komorebi.data.model.DeviceAuthRequest
import com.beeregg2001.komorebi.data.profile.ProfileRepository
import com.beeregg2001.komorebi.data.profile.ProfileSessionCoordinator
import com.beeregg2001.komorebi.data.recordCacheIdentity
import com.beeregg2001.komorebi.data.repository.jellyfin.JellyfinAuthService
import com.beeregg2001.komorebi.ui.video.smb.SmbConnectionTester
import io.ktor.http.ContentType
import io.ktor.server.application.Application
import io.ktor.server.application.call
import io.ktor.server.cio.CIO
import io.ktor.server.cio.CIOApplicationEngine
import io.ktor.server.engine.EmbeddedServer
import io.ktor.server.engine.embeddedServer
import io.ktor.server.request.receiveParameters
import io.ktor.server.response.respondText
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.routing
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.net.Inet4Address
import java.net.NetworkInterface

class SetupWebServerController(
    private val context: Context,
    private val settingsRepository: SettingsRepository,
    private val jellyfinAuthService: JellyfinAuthService,
    private val screensaverImageStore: ScreensaverImageStore,
    private val coroutineScope: CoroutineScope,
    private val connectionUpdateMutex: Mutex,
    private val onDataChanged: () -> Unit,
    private val onConnectionConfigurationChanged: suspend (before: ConnectionSettingsSnapshot, saved: ConnectionSettingsSnapshot) -> Unit,
    private val currentHonomiUserName: () -> String?,
    private val createHonomiPairing: suspend () -> Result<DeviceAuthRequest>,
    private val pollHonomiPairing: suspend (DeviceAuthRequest, () -> Boolean) -> Result<HonomiSession?>,
    private val onHonomiPaired: () -> Unit,
    private val onHonomiLogout: () -> Unit,
    private val profileRepository: ProfileRepository? = null,
    private val profileSessionCoordinator: ProfileSessionCoordinator? = null,
    private val port: Int = DEFAULT_PORT,
    private val host: String? = null,
    private val localIpProvider: () -> String = ::resolveLocalIpAddress,
    private val serverFactory: ((port: Int, host: String?, configure: Application.() -> Unit) -> EmbeddedServer<CIOApplicationEngine, CIOApplicationEngine.Configuration>)? = null,
) {
    private var ktorServer: EmbeddedServer<CIOApplicationEngine, CIOApplicationEngine.Configuration>? = null
    private val ktorServerMutex = Mutex()
    private val _localIpAddress = MutableStateFlow(localIpProvider())
    val localIpAddress: StateFlow<String> = _localIpAddress.asStateFlow()

    private val _connectionSetupState = MutableStateFlow(ConnectionSetupUiState())
    val connectionSetupState: StateFlow<ConnectionSetupUiState> = _connectionSetupState.asStateFlow()

    fun startConnectionSetup(source: String? = null) {
        _connectionSetupState.value.session?.revoke()
        _connectionSetupState.value = ConnectionSetupUiState(ConnectionSetupSession(source = source))
        startGeminiLocalServer(
            errorMessage = ContextCompat.getContextForLanguage(context)
                .getString(R.string.settings_setup_page_open_error),
        )
    }

    fun startScreensaverSetup() {
        _connectionSetupState.value.session?.revoke()
        _connectionSetupState.value = ConnectionSetupUiState(ConnectionSetupSession(source = "SCREENSAVER"))
        startGeminiLocalServer(
            errorMessage = ContextCompat.getContextForLanguage(context)
                .getString(R.string.settings_screensaver_page_open_error),
        )
    }

    fun startGeminiLocalServer(
        errorMessage: String = ContextCompat.getContextForLanguage(context)
            .getString(R.string.settings_setup_page_open_error),
    ) {
        val session = _connectionSetupState.value.session
            ?: ConnectionSetupSession().also { _connectionSetupState.value = ConnectionSetupUiState(it) }
        _localIpAddress.value = localIpProvider()

        coroutineScope.launch(Dispatchers.IO) {
            ktorServerMutex.withLock {
                if (!session.accepts(session.token) || _connectionSetupState.value.session !== session) {
                    return@withLock
                }
                if (ktorServer != null) return@withLock
                try {
                    val configure: Application.() -> Unit = { configureRoutes() }
                    val engine = serverFactory?.invoke(port, host, configure)
                        ?: if (host == null) {
                            embeddedServer(CIO, port = port, module = configure)
                        } else {
                            embeddedServer(CIO, host = host, port = port, module = configure)
                        }
                    ktorServer = engine.start(wait = false)
                    Log.i(TAG, "Started Local Server on port $port")
                } catch (error: CancellationException) {
                    throw error
                } catch (error: Exception) {
                    ktorServer = null
                    session.revoke()
                    if (_connectionSetupState.value.session === session) {
                        _connectionSetupState.value = ConnectionSetupUiState(error = errorMessage)
                    }
                    Log.e(TAG, "Failed to start Local Server", error)
                }
            }
        }
    }

    fun stopGeminiLocalServer() {
        _connectionSetupState.value.session?.revoke()
        _connectionSetupState.value = ConnectionSetupUiState()
        coroutineScope.launch(Dispatchers.IO) {
            ktorServerMutex.withLock {
                val stopping = ktorServer
                ktorServer = null
                stopping?.stop(gracePeriodMillis = 500, timeoutMillis = 1000)
                Log.i(TAG, "Stopped Local Server")
            }
        }
    }

    fun shutdown() {
        _connectionSetupState.value.session?.revoke()
        _connectionSetupState.value = ConnectionSetupUiState()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            ktorServerMutex.withLock {
                val stopping = ktorServer
                ktorServer = null
                stopping?.stop(gracePeriodMillis = 0, timeoutMillis = 1000)
            }
        }
    }

    internal suspend fun resolvedPort(): Int? = ktorServerMutex.withLock {
        ktorServer?.engine?.resolvedConnectors()?.firstOrNull()?.port
    }

    internal suspend fun isServerRunning(): Boolean = ktorServerMutex.withLock {
        ktorServer != null
    }

    private fun Application.configureRoutes() {
        routing {
            connectionSetupRoutes(
                context = context,
                session = { _connectionSetupState.value.session },
                read = {
                    settingsRepository.connectionSettings()
                        .copy(account = ConnectionAccountSettings(currentHonomiUserName()))
                },
                save = { saveWebConnectionSettings(it) },
                readAsset = { path -> context.assets.open(path).use { it.readBytes() } },
                testSmb = { req ->
                    val password = req.password ?: settingsRepository.storedSmbPassword(req.id)
                    SmbConnectionTester.test(req.ip, req.port, req.user, password)
                },
                testJellyfin = { req -> jellyfinAuthService.testJellyfinConnection(req) },
                loginJellyfin = { req -> loginJellyfinFromSetup(req) },
                logoutJellyfin = { logoutJellyfinFromSetup() },
                startJellyfinQuick = { req ->
                    jellyfinAuthService.startJellyfinQuickConnect(req.url, req.headerProfiles)
                },
                pollJellyfinQuick = { quick ->
                    jellyfinAuthService.pollJellyfinQuickConnect(quick).also { saved ->
                        if (saved) onDataChanged()
                    }
                },
            )
            screensaverSetupRoutes(
                session = { _connectionSetupState.value.session },
                store = screensaverImageStore,
                readAsset = { path -> context.assets.open(path).use { it.readBytes() } },
            )
            if (profileRepository != null && profileSessionCoordinator != null) {
                profileSetupRoutes(
                    context = context,
                    session = { _connectionSetupState.value.session },
                    profileRepository = profileRepository,
                    profileSessionCoordinator = profileSessionCoordinator,
                    onDataChanged = onDataChanged,
                )
            }
            get("/") { call.respondText(buildSetupHtml(), ContentType.Text.Html) }
            post("/submit") {
                val active = _connectionSetupState.value.session
                if (active == null) {
                    call.setupExpired(context)
                    return@post
                }
                try {
                    active.authorized(call.request.headers["X-Setup-Token"]) {
                        val form = call.receiveParameters()
                        val key = form["api_key"].orEmpty()
                        require(key.isNotBlank()) { "APIキーを入力してください。" }
                        if (!active.accepts(active.token)) throw SetupExpiredException()
                        settingsRepository.saveString(SettingsRepository.GEMINI_API_KEY, key)
                    }
                    call.respondText("保存しました。", ContentType.Text.Plain)
                } catch (error: Exception) {
                    call.setupFailure(context, error)
                }
            }
            connectionAccountRoutes(
                context = context,
                session = { _connectionSetupState.value.session },
                account = { ConnectionAccountSettings(currentHonomiUserName()) },
                origin = {
                    val config = settingsRepository.connectionSettings().sources.first { it.id == "KONOMITV" }
                    require(config.host.isNotBlank()) { "KonomiTV の接続先を保存してからログインしてください。" }
                    "${config.host}:${config.port}"
                },
                create = { createHonomiPairing().getOrThrow() },
                poll = { pairing, active ->
                    pollHonomiPairing(pairing) { active.accepts(active.token) }.getOrThrow()?.let {
                        onHonomiPaired()
                        ConnectionAccountSettings(it.userName)
                    }
                },
                logout = onHonomiLogout,
            )
        }
    }

    internal suspend fun loginJellyfinFromSetup(
        req: JellyfinLoginRequest,
    ): ConnectionJellyfinSettings = connectionUpdateMutex.withLock {
        val outcome = try {
            jellyfinAuthService.authenticateJellyfinCredentials(
                serverUrl = req.url,
                username = req.username,
                password = req.password.orEmpty(),
                apiToken = "",
                submittedAccess = req.headerProfiles,
            )
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (e: Exception) {
            throw IllegalArgumentException(
                e.message ?: ContextCompat.getContextForLanguage(context)
                    .getString(R.string.settings_jellyfin_connection_failed)
            )
        }
        val active = _connectionSetupState.value.session ?: throw SetupExpiredException()
        if (!active.accepts(active.token) || _connectionSetupState.value.session !== active) {
            throw SetupExpiredException()
        }
        settingsRepository.saveJellyfinCredentials(
            url = outcome.url,
            username = outcome.username,
            userId = outcome.userId,
            accessToken = outcome.accessToken,
            enabled = true,
        )
        onDataChanged()
        ConnectionJellyfinSettings(
            enabled = true,
            url = outcome.url,
            username = outcome.username,
            tokenConfigured = true,
        )
    }

    internal suspend fun logoutJellyfinFromSetup(): ConnectionJellyfinSettings = connectionUpdateMutex.withLock {
        val active = _connectionSetupState.value.session ?: throw SetupExpiredException()
        if (!active.accepts(active.token) || _connectionSetupState.value.session !== active) {
            throw SetupExpiredException()
        }
        settingsRepository.clearJellyfinCredentials(keepUrl = true)
        onDataChanged()
        settingsRepository.connectionSettings().jellyfin
    }

    internal suspend fun saveWebConnectionSettings(
        snapshot: ConnectionSettingsSnapshot,
    ): ConnectionSettingsSnapshot = connectionUpdateMutex.withLock {
        val before = settingsRepository.connectionSettings()
        val beforeJellyfin = settingsRepository.jellyfinSettingsSnapshot()
        if (settingsRepository.recordCacheOwner.first() == null) {
            settingsRepository.setRecordCacheOwner(before.recordCacheIdentity() ?: "unowned")
        }
        var preparedSnapshot = snapshot
        var resolvedJellyfinUserId: String? = null
        val submittedJellyfin = snapshot.jellyfin
        val jellyfinRawUrl = submittedJellyfin.url.trim()
        if (jellyfinRawUrl.isEmpty()) {
            preparedSnapshot = snapshot.copy(
                jellyfin = ConnectionJellyfinSettings(
                    enabled = false,
                    url = "",
                    username = "",
                    password = null,
                    apiToken = "",
                ),
            )
        } else {
            val normalizedUrl = ConnectionSourcePolicy.normalizeJellyfinUrl(jellyfinRawUrl)
            require(normalizedUrl.isNotBlank()) {
                ContextCompat.getContextForLanguage(context)
                    .getString(R.string.settings_jellyfin_invalid_url_example)
            }
            val submittedToken = submittedJellyfin.apiToken?.trim()
            val submittedPassword = submittedJellyfin.password
            val hasNewToken = !submittedToken.isNullOrBlank()
            val hasNewPassword = submittedPassword != null
            val existingMatches = beforeJellyfin.url == normalizedUrl &&
                beforeJellyfin.accessToken.isNotBlank() &&
                (submittedJellyfin.username.isBlank() || beforeJellyfin.username == submittedJellyfin.username.trim())
            if (!submittedJellyfin.enabled) {
                if (existingMatches && beforeJellyfin.enabled) {
                    resolvedJellyfinUserId = beforeJellyfin.userId
                    preparedSnapshot = snapshot.copy(
                        jellyfin = submittedJellyfin.copy(
                            enabled = true,
                            url = normalizedUrl,
                            username = beforeJellyfin.username,
                            password = null,
                            apiToken = null,
                        ),
                    )
                } else {
                    preparedSnapshot = snapshot.copy(
                        jellyfin = ConnectionJellyfinSettings(
                            enabled = false,
                            url = normalizedUrl,
                            username = "",
                            password = null,
                            apiToken = "",
                        ),
                    )
                }
            } else if (hasNewToken ||
                (hasNewPassword && (submittedPassword.isNotEmpty() || !existingMatches)) ||
                (!existingMatches && submittedJellyfin.username.isNotBlank())
            ) {
                val outcome = try {
                    jellyfinAuthService.authenticateJellyfinCredentials(
                        serverUrl = normalizedUrl,
                        username = submittedJellyfin.username,
                        password = submittedPassword.orEmpty(),
                        apiToken = submittedToken.orEmpty(),
                        submittedAccess = snapshot.headerProfiles,
                    )
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (e: Exception) {
                    throw IllegalArgumentException(
                        e.message ?: ContextCompat.getContextForLanguage(context)
                            .getString(R.string.settings_jellyfin_connection_failed)
                    )
                }
                resolvedJellyfinUserId = outcome.userId
                preparedSnapshot = snapshot.copy(
                    jellyfin = submittedJellyfin.copy(
                        url = outcome.url,
                        username = outcome.username,
                        password = null,
                        apiToken = outcome.accessToken,
                    ),
                )
            } else if (existingMatches && submittedToken == null) {
                resolvedJellyfinUserId = beforeJellyfin.userId
                preparedSnapshot = snapshot.copy(
                    jellyfin = submittedJellyfin.copy(
                        url = normalizedUrl,
                        username = beforeJellyfin.username,
                        password = null,
                        apiToken = null,
                    ),
                )
            } else {
                preparedSnapshot = snapshot.copy(
                    jellyfin = ConnectionJellyfinSettings(
                        enabled = false,
                        url = normalizedUrl,
                        username = "",
                        password = null,
                        apiToken = "",
                    ),
                )
            }
        }
        val active = _connectionSetupState.value.session ?: throw SetupExpiredException()
        val saved = settingsRepository.saveConnectionSettings(preparedSnapshot, jellyfinUserId = resolvedJellyfinUserId) {
            if (!active.accepts(active.token) || _connectionSetupState.value.session !== active) {
                throw SetupExpiredException()
            }
        }
        onConnectionConfigurationChanged(before, saved)
        if (before.jellyfin != saved.jellyfin || resolvedJellyfinUserId != null) {
            onDataChanged()
        }
        saved.copy(account = ConnectionAccountSettings(currentHonomiUserName()))
    }

    internal fun buildSetupHtml(): String {
        return """
            <!DOCTYPE html>
            <html lang="ja">
            <head><meta charset="UTF-8"><meta name="viewport" content="width=device-width, initial-scale=1.0"><title>AIコンシェルジュ設定</title>
                <style>body { font-family: sans-serif; background-color: #f0f2f5; display: flex; justify-content: center; padding: 20px; } .card { background: white; padding: 30px; border-radius: 12px; box-shadow: 0 4px 12px rgba(0,0,0,0.1); width: 100%; max-width: 500px;} h2 { color: #1a73e8; text-align: center; } .step { background: #e8f0fe; padding: 15px; border-radius: 8px; margin-bottom: 20px; } .btn { display: block; width: 100%; padding: 15px; background: #34a853; color: white; text-align: center; text-decoration: none; border-radius: 8px; font-weight: bold; font-size: 16px; margin-top: 10px; box-sizing: border-box; } input { width: 100%; padding: 15px; margin: 10px 0; border: 2px solid #ccc; border-radius: 8px; box-sizing: border-box; font-size: 16px; } button { width: 100%; padding: 15px; background: #1a73e8; color: white; border: none; border-radius: 8px; font-size: 16px; font-weight: bold; cursor: pointer; }</style>
            </head>
            <body>
                <div class="card"><h2>AIコンシェルジュ連携</h2>
                    <div class="step"><p><b>Step 1:</b> 以下のボタンからGoogle AI Studioを開き、APIキー(AIzaSy...)を作成してコピーしてください。</p><a href="https://aistudio.google.com/app/apikey" target="_blank" class="btn">GoogleからAPIキーを取得</a></div>
                    <div class="step"><p><b>Step 2:</b> コピーしたAPIキーを下に貼り付けて、送信ボタンを押してください。</p>
                        <form id="setup-form"><input type="password" name="api_key" placeholder="AIzaSy..." required><button type="submit">テレビに送信する</button></form><p id="result" role="status"></p>
                        <script>
                        const token = location.hash.slice(1);
                        const form = document.getElementById('setup-form');
                        const result = document.getElementById('result');
                        if (!token) { result.textContent = 'テレビで設定ページを開き直してください。'; form.querySelector('button').disabled = true; }
                        form.addEventListener('submit', async (event) => {
                            event.preventDefault(); const button = form.querySelector('button'); button.disabled = true;
                            try {
                                const response = await fetch('/submit', {method: 'POST', headers: {'X-Setup-Token': token}, body: new URLSearchParams(new FormData(form))});
                                if (!response.ok) { const error = await response.json(); throw new Error(error.message); }
                                result.textContent = await response.text();
                            } catch (error) { result.textContent = error.message || '保存できませんでした。再試行してください。'; }
                            finally { button.disabled = false; }
                        });
                        </script>
                    </div>
                </div>
            </body></html>
        """.trimIndent()
    }

    companion object {
        private const val TAG = "SetupWebServerController"
        const val DEFAULT_PORT = 8081

        fun resolveLocalIpAddress(): String {
            try {
                val interfaces = NetworkInterface.getNetworkInterfaces()
                for (intf in interfaces) {
                    for (addr in intf.inetAddresses) {
                        if (!addr.isLoopbackAddress && addr is Inet4Address) {
                            return addr.hostAddress ?: ""
                        }
                    }
                }
            } catch (_: Exception) {
            }
            return "127.0.0.1"
        }
    }
}
