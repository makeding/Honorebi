package com.beeregg2001.komorebi.data.repository.jellyfin

import android.content.Context
import android.os.Build
import android.util.Log
import androidx.core.content.ContextCompat
import com.beeregg2001.komorebi.BuildConfig
import com.beeregg2001.komorebi.R
import com.beeregg2001.komorebi.data.ConnectionHeaderProfiles
import com.beeregg2001.komorebi.data.ConnectionSourcePolicy
import com.beeregg2001.komorebi.data.JellyfinSettingsSnapshot
import com.beeregg2001.komorebi.data.SettingsRepository
import com.beeregg2001.komorebi.data.api.interceptor.CloudflareAccessConfiguration
import com.beeregg2001.komorebi.data.network.HeaderProfileBackend
import com.beeregg2001.komorebi.data.network.HeaderProfileBackends
import com.beeregg2001.komorebi.data.network.HeaderProfileConfiguration
import com.beeregg2001.komorebi.data.network.HeaderProfileSettings
import com.beeregg2001.komorebi.data.network.HeaderProfileTarget
import com.beeregg2001.komorebi.data.resolve
import com.beeregg2001.komorebi.setup.JellyfinConnectionTestRequest
import com.beeregg2001.komorebi.setup.JellyfinConnectionTestResult
import com.beeregg2001.komorebi.util.SharedGson
import com.google.gson.JsonObject
import com.google.gson.JsonSyntaxException
import com.google.gson.reflect.TypeToken
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.net.URLEncoder
import javax.inject.Inject
import javax.inject.Named
import javax.inject.Singleton

data class JellyfinAuthOutcome(
    val url: String,
    val username: String,
    val userId: String,
    val accessToken: String,
    val deviceId: String,
)

data class JellyfinQuickConnect(
    val code: String,
    val secret: String,
    val url: String,
    val deviceId: String,
    val access: ConnectionHeaderProfiles?,
)

@Singleton
class JellyfinAuthService @Inject constructor(
    @ApplicationContext private val context: Context,
    private val settingsRepository: SettingsRepository,
    @Named("access") private val accessOkHttpClient: OkHttpClient,
) {
    private val gson get() = SharedGson.instance

    fun buildJellyfinAuthHeader(deviceId: String, token: String? = null): String =
        formatJellyfinAuthHeader(
            deviceId = deviceId,
            token = token,
            deviceModel = Build.MODEL,
            appVersion = BuildConfig.VERSION_NAME,
        )

    internal fun formatJellyfinAuthHeader(
        deviceId: String,
        token: String? = null,
        deviceModel: String?,
        appVersion: String,
    ): String {
        val device = (deviceModel ?: "Android TV")
            .replace("\"", "'")
            .filter { !it.isISOControl() }
            .ifBlank { "Android TV" }
        val version = appVersion.replace("\"", "'").ifBlank { "1.0.0" }
        val base = """MediaBrowser Client="Honorebi", Device="$device", DeviceId="$deviceId", Version="$version""""
        return if (token.isNullOrBlank()) base else """$base, Token="$token""""
    }

    internal fun effectiveJellyfinAccessConfig(
        normalizedUrl: String,
        submittedAccess: ConnectionHeaderProfiles? = null,
    ): CloudflareAccessConfiguration {
        val base = settingsRepository.awaitCloudflareAccessConfigurationBlocking()
        val config = base.headerProfiles
        val profiles = submittedAccess?.resolve(config?.settings ?: HeaderProfileSettings(), context)
            ?: config?.settings ?: HeaderProfileSettings()
        return base.copy(
            headerProfiles = HeaderProfileConfiguration(
                profiles,
                config?.targets.orEmpty().filterNot { it.backend == HeaderProfileBackends.JELLYFIN } +
                    HeaderProfileTarget(HeaderProfileBackends.JELLYFIN, normalizedUrl),
            ),
        )
    }

    internal fun ensureNotHtmlResponse(contentType: String, body: String, normalizedUrl: String) {
        if (contentType.contains("text/html", ignoreCase = true) || body.trimStart().startsWith("<")) {
            Log.w(TAG, "Jellyfin returned HTML instead of JSON for $normalizedUrl (possible Cloudflare Access redirect)")
            throw IllegalStateException(
                ContextCompat.getContextForLanguage(context).getString(R.string.settings_jellyfin_html_response)
            )
        }
    }

    private suspend fun jellyfinQuickRequest(
        url: String,
        deviceId: String,
        access: ConnectionHeaderProfiles?,
        path: String,
        body: String? = null,
    ): JsonObject = withContext(Dispatchers.IO) {
        val builder = Request.Builder().url(url + path)
            .tag(HeaderProfileBackend::class.java, HeaderProfileBackend(HeaderProfileBackends.JELLYFIN))
            .tag(CloudflareAccessConfiguration::class.java, effectiveJellyfinAccessConfig(url, access))
            .header("Authorization", buildJellyfinAuthHeader(deviceId))
            .header("Accept", "application/json")
        if (body != null) builder.post(body.toRequestBody(JSON_MEDIA_TYPE))
        accessOkHttpClient.newCall(builder.build()).execute().use { response ->
            val responseBody = response.body.string()
            if (!response.isSuccessful) {
                throw IllegalStateException(
                    ContextCompat.getContextForLanguage(context)
                        .getString(R.string.settings_quick_connect_http_error, response.code)
                )
            }
            ensureNotHtmlResponse(response.header("Content-Type").orEmpty(), responseBody, url)
            gson.fromJson(responseBody, JsonObject::class.java)
        }
    }

    suspend fun startJellyfinQuickConnect(
        rawUrl: String,
        access: ConnectionHeaderProfiles? = null,
    ): JellyfinQuickConnect {
        val url = ConnectionSourcePolicy.normalizeJellyfinUrl(rawUrl)
        require(url.isNotBlank()) {
            ContextCompat.getContextForLanguage(context).getString(R.string.settings_jellyfin_url_missing)
        }
        val deviceId = settingsRepository.getOrCreateJellyfinDeviceId()
        val result = jellyfinQuickRequest(url, deviceId, access, "/QuickConnect/Initiate", "{}")
        return JellyfinQuickConnect(
            code = result.get("Code").asString,
            secret = result.get("Secret").asString,
            url = url,
            deviceId = deviceId,
            access = access,
        )
    }

    suspend fun pollJellyfinQuickConnect(session: JellyfinQuickConnect): Boolean {
        val encodedSecret = URLEncoder.encode(session.secret, "UTF-8")
        val state = jellyfinQuickRequest(
            session.url,
            session.deviceId,
            session.access,
            "/QuickConnect/Connect?secret=$encodedSecret",
        )
        if (!state.get("Authenticated").asBoolean) return false
        val result = jellyfinQuickRequest(
            session.url,
            session.deviceId,
            session.access,
            "/Users/AuthenticateWithQuickConnect",
            gson.toJson(mapOf("Secret" to session.secret)),
        )
        val user = result.getAsJsonObject("User")
        settingsRepository.saveJellyfinCredentials(
            url = session.url,
            username = user.get("Name").asString,
            userId = user.get("Id").asString,
            accessToken = result.get("AccessToken").asString,
            deviceId = session.deviceId,
            enabled = true,
        )
        return true
    }

    suspend fun authenticateJellyfinCredentials(
        serverUrl: String,
        username: String,
        password: String,
        apiToken: String,
        submittedAccess: ConnectionHeaderProfiles? = null,
    ): JellyfinAuthOutcome = withContext(Dispatchers.IO) {
        val normalizedUrl = ConnectionSourcePolicy.normalizeJellyfinUrl(serverUrl)
        require(normalizedUrl.isNotBlank()) {
            ContextCompat.getContextForLanguage(context).getString(R.string.settings_jellyfin_invalid_url_example)
        }
        val cleanToken = apiToken.trim()
        val cleanUser = username.trim()
        require(cleanToken.isNotBlank() || cleanUser.isNotBlank()) {
            ContextCompat.getContextForLanguage(context).getString(R.string.settings_jellyfin_missing_credentials)
        }
        val deviceId = settingsRepository.getOrCreateJellyfinDeviceId()
        val accessConfig = effectiveJellyfinAccessConfig(normalizedUrl, submittedAccess)
        try {
            if (cleanToken.isNotBlank()) {
                val (resolvedUser, resolvedUserId) = verifyJellyfinApiToken(
                    normalizedUrl = normalizedUrl,
                    deviceId = deviceId,
                    token = cleanToken,
                    fallbackUsername = cleanUser,
                    accessConfig = accessConfig,
                )
                JellyfinAuthOutcome(
                    url = normalizedUrl,
                    username = resolvedUser,
                    userId = resolvedUserId,
                    accessToken = cleanToken,
                    deviceId = deviceId,
                )
            } else {
                val payload = gson.toJson(mapOf("Username" to cleanUser, "Pw" to password))
                val request = Request.Builder()
                    .url("$normalizedUrl/Users/AuthenticateByName")
                    .tag(HeaderProfileBackend::class.java, HeaderProfileBackend(HeaderProfileBackends.JELLYFIN))
                    .tag(CloudflareAccessConfiguration::class.java, accessConfig)
                    .header("Authorization", buildJellyfinAuthHeader(deviceId))
                    .header("Accept", "application/json")
                    .post(payload.toRequestBody(JSON_MEDIA_TYPE))
                    .build()
                accessOkHttpClient.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) {
                        Log.w(TAG, "Jellyfin AuthenticateByName failed: HTTP ${response.code} for $normalizedUrl")
                        throw IllegalStateException(
                            when (response.code) {
                                400, 401, 403 -> ContextCompat.getContextForLanguage(context)
                                    .getString(R.string.settings_jellyfin_invalid_credentials)
                                404 -> ContextCompat.getContextForLanguage(context)
                                    .getString(R.string.settings_jellyfin_server_not_found)
                                else -> ContextCompat.getContextForLanguage(context)
                                    .getString(R.string.settings_jellyfin_http_error, response.code)
                            }
                        )
                    }
                    val contentType = response.header("Content-Type").orEmpty()
                    val body = response.body.string()
                    ensureNotHtmlResponse(contentType, body, normalizedUrl)
                    val parsed = gson.fromJson<Map<String, Any?>>(body, MAP_TYPE)
                        ?: throw IllegalStateException(
                            ContextCompat.getContextForLanguage(context)
                                .getString(R.string.settings_jellyfin_invalid_response)
                        )
                    val accessToken = (parsed["AccessToken"] as? String)?.trim().orEmpty()
                    if (accessToken.isBlank()) {
                        throw IllegalStateException(
                            ContextCompat.getContextForLanguage(context)
                                .getString(R.string.settings_jellyfin_missing_access_token)
                        )
                    }
                    @Suppress("UNCHECKED_CAST")
                    val userMap = parsed["User"] as? Map<String, Any?>
                    val resolvedUserId = (userMap?.get("Id") as? String).orEmpty()
                    val resolvedUsername = (userMap?.get("Name") as? String)?.ifBlank { cleanUser } ?: cleanUser
                    JellyfinAuthOutcome(
                        url = normalizedUrl,
                        username = resolvedUsername,
                        userId = resolvedUserId,
                        accessToken = accessToken,
                        deviceId = deviceId,
                    )
                }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (e: IllegalArgumentException) {
            throw e
        } catch (e: IllegalStateException) {
            throw e
        } catch (e: JsonSyntaxException) {
            Log.w(TAG, "Jellyfin response JSON parse failed for $normalizedUrl", e)
            throw IllegalStateException(
                ContextCompat.getContextForLanguage(context).getString(R.string.settings_jellyfin_invalid_response)
            )
        } catch (e: IOException) {
            Log.w(TAG, "Jellyfin I/O error for $normalizedUrl", e)
            throw IllegalStateException(
                ContextCompat.getContextForLanguage(context).getString(R.string.settings_jellyfin_network_error)
            )
        } catch (e: Exception) {
            Log.w(TAG, "Jellyfin unexpected auth error for $normalizedUrl", e)
            throw IllegalStateException(
                ContextCompat.getContextForLanguage(context).getString(R.string.settings_jellyfin_connect_error)
            )
        }
    }

    suspend fun connectJellyfin(
        serverUrl: String,
        username: String,
        password: String,
        apiToken: String = "",
    ): Result<JellyfinSettingsSnapshot> = withContext(Dispatchers.IO) {
        runCatching {
            val outcome = authenticateJellyfinCredentials(serverUrl, username, password, apiToken)
            settingsRepository.saveJellyfinCredentials(
                url = outcome.url,
                username = outcome.username,
                userId = outcome.userId,
                accessToken = outcome.accessToken,
                deviceId = outcome.deviceId,
                enabled = true,
            )
        }
    }

    internal fun verifyJellyfinApiToken(
        normalizedUrl: String,
        deviceId: String,
        token: String,
        fallbackUsername: String,
        accessConfig: CloudflareAccessConfiguration = effectiveJellyfinAccessConfig(normalizedUrl),
    ): Pair<String, String> {
        val meRequest = Request.Builder()
            .url("$normalizedUrl/Users/Me")
            .tag(HeaderProfileBackend::class.java, HeaderProfileBackend(HeaderProfileBackends.JELLYFIN))
            .tag(CloudflareAccessConfiguration::class.java, accessConfig)
            .header("Authorization", buildJellyfinAuthHeader(deviceId, token))
            .header("Accept", "application/json")
            .get()
            .build()
        accessOkHttpClient.newCall(meRequest).execute().use { response ->
            if (response.isSuccessful) {
                val contentType = response.header("Content-Type").orEmpty()
                val body = response.body.string()
                ensureNotHtmlResponse(contentType, body, normalizedUrl)
                val parsed = runCatching { gson.fromJson<Map<String, Any?>>(body, MAP_TYPE) }.getOrNull()
                val name = (parsed?.get("Name") as? String)?.takeIf { it.isNotBlank() }
                    ?: fallbackUsername.ifBlank { "API Key" }
                val id = (parsed?.get("Id") as? String).orEmpty()
                return name to id
            }
            if (response.code == 401 || response.code == 403) {
                Log.w(TAG, "Jellyfin /Users/Me rejected token: HTTP ${response.code} for $normalizedUrl")
                throw IllegalStateException(
                    ContextCompat.getContextForLanguage(context)
                        .getString(R.string.settings_jellyfin_invalid_api_token)
                )
            }
        }
        val infoRequest = Request.Builder()
            .url("$normalizedUrl/System/Info")
            .tag(HeaderProfileBackend::class.java, HeaderProfileBackend(HeaderProfileBackends.JELLYFIN))
            .tag(CloudflareAccessConfiguration::class.java, accessConfig)
            .header("Authorization", buildJellyfinAuthHeader(deviceId, token))
            .header("Accept", "application/json")
            .get()
            .build()
        accessOkHttpClient.newCall(infoRequest).execute().use { response ->
            if (!response.isSuccessful) {
                Log.w(TAG, "Jellyfin /System/Info failed: HTTP ${response.code} for $normalizedUrl")
                throw IllegalStateException(
                    when (response.code) {
                        401, 403 -> ContextCompat.getContextForLanguage(context)
                            .getString(R.string.settings_jellyfin_invalid_api_token)
                        404 -> ContextCompat.getContextForLanguage(context)
                            .getString(R.string.settings_jellyfin_server_not_found)
                        else -> ContextCompat.getContextForLanguage(context)
                            .getString(R.string.settings_jellyfin_http_error, response.code)
                    }
                )
            }
            val contentType = response.header("Content-Type").orEmpty()
            val body = response.body.string()
            ensureNotHtmlResponse(contentType, body, normalizedUrl)
            return fallbackUsername.ifBlank { "API Key" } to ""
        }
    }

    suspend fun testJellyfinConnection(
        req: JellyfinConnectionTestRequest,
    ): JellyfinConnectionTestResult = withContext(Dispatchers.IO) {
        val normalizedUrl = ConnectionSourcePolicy.normalizeJellyfinUrl(req.url)
        if (normalizedUrl.isBlank()) {
            return@withContext JellyfinConnectionTestResult(
                ok = false,
                code = "INVALID_URL",
                message = ContextCompat.getContextForLanguage(context)
                    .getString(R.string.settings_jellyfin_invalid_url_example),
            )
        }
        val hasNewSecret = !req.apiToken.isNullOrBlank() || req.password != null
        val stored = settingsRepository.jellyfinSettingsSnapshot()
        val existingMatches = stored.url == normalizedUrl && stored.accessToken.isNotBlank() &&
            (req.username.isBlank() || stored.username == req.username.trim())
        return@withContext try {
            if (hasNewSecret || (!existingMatches && req.username.isNotBlank())) {
                val outcome = authenticateJellyfinCredentials(
                    serverUrl = normalizedUrl,
                    username = req.username,
                    password = req.password.orEmpty(),
                    apiToken = req.apiToken.orEmpty(),
                )
                JellyfinConnectionTestResult(
                    ok = true,
                    username = outcome.username,
                    message = ContextCompat.getContextForLanguage(context)
                        .getString(R.string.settings_jellyfin_connection_success, outcome.username),
                )
            } else if (existingMatches) {
                val deviceId = settingsRepository.getOrCreateJellyfinDeviceId()
                val (resolvedUser, _) = verifyJellyfinApiToken(
                    normalizedUrl = normalizedUrl,
                    deviceId = deviceId,
                    token = stored.accessToken,
                    fallbackUsername = stored.username,
                    accessConfig = effectiveJellyfinAccessConfig(normalizedUrl),
                )
                JellyfinConnectionTestResult(
                    ok = true,
                    username = resolvedUser,
                    message = ContextCompat.getContextForLanguage(context)
                        .getString(R.string.settings_jellyfin_connection_success_resolved, resolvedUser),
                )
            } else {
                JellyfinConnectionTestResult(
                    ok = false,
                    code = "CREDENTIALS_REQUIRED",
                    message = ContextCompat.getContextForLanguage(context)
                        .getString(R.string.settings_jellyfin_missing_credentials),
                )
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (e: Exception) {
            JellyfinConnectionTestResult(
                ok = false,
                code = "JELLYFIN_AUTH_FAILED",
                message = e.message ?: ContextCompat.getContextForLanguage(context)
                    .getString(R.string.settings_jellyfin_connection_failed),
            )
        }
    }

    private companion object {
        const val TAG = "JellyfinAuthService"
        val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
        val MAP_TYPE = object : TypeToken<Map<String, Any?>>() {}.type
    }
}
