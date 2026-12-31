package com.beeregg2001.komorebi.data.auth

import com.beeregg2001.komorebi.data.SettingsRepository
import android.content.Context
import android.os.Build
import android.provider.Settings
import com.beeregg2001.komorebi.data.network.HeaderProfileBackend
import com.beeregg2001.komorebi.data.network.HeaderProfileBackends
import com.beeregg2001.komorebi.data.model.*
import com.google.gson.Gson
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import javax.inject.Inject
import javax.inject.Singleton

internal fun Context.honomiDeviceName(): String {
    val name = Settings.Global.getString(contentResolver, "device_name")
        ?: Settings.Secure.getString(contentResolver, "bluetooth_name")
    return (name?.takeIf { it.isNotBlank() } ?: listOf(Build.MANUFACTURER, Build.MODEL)
        .filter { it.isNotBlank() }.joinToString(" ").ifBlank { "Honorebi" }).take(100)
}

@Singleton
class HonomiAuthRepository @Inject constructor(
    private val settingsRepository: SettingsRepository,
    private val sessionStore: HonomiSessionStore,
    okHttpClient: OkHttpClient,
    private val gson: Gson,
) {
    private val loginClient = okHttpClient
    val session: StateFlow<HonomiSession?> = sessionStore.sessionFlow

    suspend fun createPairing(deviceName: String): Result<DeviceAuthRequest> = withContext(Dispatchers.IO) {
        runCatching {
            val origin = currentOrigin()
            val request = Request.Builder()
                .url(origin.newBuilder().addPathSegments("api/users/device-auth").build())
                .post(gson.toJson(DeviceAuthCreateRequest(deviceName)).toRequestBody(JSON))
                .build()
            loginClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) error("ペアリングを開始できませんでした (HTTP ${response.code})")
                gson.fromJson(response.body.charStream(), DeviceAuthRequest::class.java).let { pairing ->
                    pairing.copy(verificationUrl = origin.resolve(pairing.verificationUrl)?.toString()
                        ?: error("確認 URL が不正です"))
                }
            }
        }
    }

    suspend fun pollPairing(pairing: DeviceAuthRequest, maySaveSession: () -> Boolean = { true }): Result<HonomiSession?> = withContext(Dispatchers.IO) {
        runCatching {
            val origin = currentOrigin()
            val tokenRequest = Request.Builder()
                .url(origin.newBuilder().addPathSegments("api/users/device-auth/token").build())
                .post(gson.toJson(DeviceAuthTokenRequest(pairing.deviceCode)).toRequestBody(JSON))
                .build()
            val token = loginClient.newCall(tokenRequest).execute().use { response ->
                if (response.code == 202) return@runCatching null
                if (!response.isSuccessful) error("ペアリングに失敗しました (HTTP ${response.code})")
                gson.fromJson(response.body.charStream(), UserAccessToken::class.java).accessToken
            }
            val userRequest = Request.Builder()
                .url(origin.newBuilder().addPathSegments("api/users/me").build())
                .header("Authorization", "Bearer $token")
                .build()
            val user = loginClient.newCall(userRequest).execute().use { response ->
                if (!response.isSuccessful) error("アカウント情報を確認できませんでした (HTTP ${response.code})")
                gson.fromJson(response.body.charStream(), KonomiUser::class.java)
            }
            HonomiSession(canonicalOrigin(origin), token, user.id, user.name).also {
                currentCoroutineContext().ensureActive()
                check(maySaveSession()) { "設定ページの有効期限が切れました。テレビで開き直してください。" }
                synchronized(sessionStore) {
                    sessionStore.save(it)
                }
                settingsRepository.setHonomiSessionExpired(false)
            }
        }
    }

    fun reloadFromStore() {
        sessionStore.reloadFromAccount()
    }

    suspend fun logout(): HonomiSession? {
        val previous = synchronized(sessionStore) {
            val session = sessionStore.current()
            sessionStore.clear()
            session
        }
        settingsRepository.setHonomiSessionExpired(false)
        return previous
    }

    suspend fun revokeLogin(session: HonomiSession, client: OkHttpClient) = withContext(Dispatchers.IO) {
        // ログアウト中にプロフィールが切り替わっても、元の接続先とトークンの組だけを使う。
        val request = Request.Builder()
            .url(session.origin.toHttpUrl().newBuilder().addPathSegments("api/users/me/sessions/current").build())
            .header("Authorization", "Bearer ${session.token}")
            .tag(HeaderProfileBackend::class.java, HeaderProfileBackend(HeaderProfileBackends.KONOMITV))
            .delete().build()
        try {
            client.newCall(request).execute().close()
        } catch (_: java.io.IOException) {
            // オフラインでも端末のログアウトは完了している。
        }
    }

    suspend fun expireSession(session: HonomiSession) {
        val expired = synchronized(sessionStore) {
            if (sessionStore.isCurrent(session)) {
                sessionStore.clear()
                true
            } else false
        }
        if (expired) settingsRepository.setHonomiSessionExpired(true)
    }

    private suspend fun currentOrigin(): HttpUrl {
        val ip = settingsRepository.konomiIp.first().trimEnd('/')
        val port = settingsRepository.konomiPort.first().toIntOrNull() ?: error("ポート番号が不正です")
        val base = com.beeregg2001.komorebi.common.UrlBuilder.formatBaseUrl(ip, port.toString(), "https").toHttpUrl()
        return base.newBuilder().encodedPath("/").query(null).fragment(null).build()
    }

    private fun canonicalOrigin(url: HttpUrl): String = "${url.scheme}://${url.host}:${url.port}"

    private companion object {
        val JSON = "application/json; charset=utf-8".toMediaType()
    }
}
