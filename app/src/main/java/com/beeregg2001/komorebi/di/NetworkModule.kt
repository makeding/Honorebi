package com.beeregg2001.komorebi.di

import com.beeregg2001.komorebi.data.api.interceptor.BackendOriginInterceptor
import com.beeregg2001.komorebi.data.api.interceptor.BackendApiResponseInterceptor
import com.beeregg2001.komorebi.data.SettingsRepository
import com.beeregg2001.komorebi.BuildConfig
import com.beeregg2001.komorebi.common.UrlBuilder
import com.beeregg2001.komorebi.data.api.KonomiApi
import com.beeregg2001.komorebi.data.api.HistorySyncBackendTarget
import com.beeregg2001.komorebi.data.api.OfflineBackendTarget
import com.beeregg2001.komorebi.data.api.epgstation.EpgStationApi
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinAuthHeader
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinServerConfig
import com.beeregg2001.komorebi.data.api.jellyfin.isReady
import com.beeregg2001.komorebi.data.api.jellyfin.toServerConfig
import com.beeregg2001.komorebi.data.auth.HonomiSessionStore
import com.beeregg2001.komorebi.data.auth.HonomiAuthRepository
import com.beeregg2001.komorebi.data.api.interceptor.BackendApiException
import com.beeregg2001.komorebi.data.api.interceptor.CloudflareAccessConfiguration
import com.beeregg2001.komorebi.data.api.interceptor.CloudflareAccessInterceptor
import com.beeregg2001.komorebi.data.network.purposeScopedHttpClient
import com.beeregg2001.komorebi.data.network.HeaderProfileBackend
import com.beeregg2001.komorebi.data.network.HeaderProfileBackends
import com.beeregg2001.komorebi.util.SharedGson
import com.google.gson.Gson
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import java.util.concurrent.atomic.AtomicReference
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Interceptor
import okhttp3.ConnectionPool
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import java.io.IOException
import java.util.concurrent.TimeUnit
import javax.inject.Singleton
import javax.inject.Named

@Module
@InstallIn(SingletonComponent::class)
object NetworkModule {

    @Provides
    @Singleton
    @Named("sharedConnectionPool")
    fun provideSharedConnectionPool(): ConnectionPool = ConnectionPool()

    @Provides
    @Singleton
    fun provideOkHttpClient(
        settingsRepository: SettingsRepository,
        sessionStore: HonomiSessionStore,
        authRepository: dagger.Lazy<HonomiAuthRepository>,
        cloudflareAccessInterceptor: CloudflareAccessInterceptor,
        @Named("sharedConnectionPool") connectionPool: ConnectionPool,
    ): OkHttpClient {
        val logging = HttpLoggingInterceptor().apply {
            redactHeader("Authorization")
            redactHeader(CloudflareAccessConfiguration.CLIENT_ID_HEADER)
            redactHeader(CloudflareAccessConfiguration.CLIENT_SECRET_HEADER)
            level =
                if (BuildConfig.DEBUG) HttpLoggingInterceptor.Level.BASIC else HttpLoggingInterceptor.Level.NONE
        }

        return purposeScopedHttpClient(connectionPool) {
            connectTimeout(30, TimeUnit.SECONDS)
            readTimeout(30, TimeUnit.SECONDS)
            writeTimeout(30, TimeUnit.SECONDS)
            // ★ 修正: Interceptorを明示的に指定し、SettingsRepositoryから正しくURLを取得する
            addInterceptor(BackendOriginInterceptor {
                settingsRepository.awaitCloudflareAccessConfigurationBlocking()
            })
            addInterceptor(Interceptor { chain ->
                val request = chain.request()
                val pinnedHistory = request.tag(HistorySyncBackendTarget::class.java)
                val offline = request.tag(OfflineBackendTarget::class.java)
                if (offline != null && sessionStore.currentProfileId() != offline.profileId) {
                    throw java.io.IOException("Offline download profile changed")
                }
                val session = sessionStore.current()
                if (offline != null && sessionStore.currentProfileId() != offline.profileId) {
                    throw java.io.IOException("Offline download profile changed")
                }
                val requestOrigin = "${request.url.scheme}://${request.url.host}:${request.url.port}"
                val authenticated = if (pinnedHistory != null) {
                    request.newBuilder().header("Authorization", pinnedHistory.authorization).build()
                } else if (session != null && session.origin == requestOrigin) {
                    request.newBuilder().header("Authorization", "Bearer ${session.token}").build()
                } else request
                val isSessionRequest = session != null && session.origin == requestOrigin &&
                    authenticated.header("Authorization") == "Bearer ${session.token}"
                try {
                    val response = chain.proceed(authenticated)
                    if (isSessionRequest && response.code == 401 && response.priorResponse == null) {
                        runBlocking { authRepository.get().expireSession(session!!) }
                    }
                    response
                } catch (failure: BackendApiException) {
                    if (isSessionRequest && failure.status == 401 && failure.safeCode == "BACKEND_AUTH_DENIED") {
                        runBlocking { authRepository.get().expireSession(session!!) }
                    }
                    throw failure
                }
            })
            // WebSocket handshakes execute application interceptors but not network
            // interceptors, so scope the first handshake here as well.
            addInterceptor(cloudflareAccessInterceptor)
            addInterceptor(logging)
            addNetworkInterceptor(cloudflareAccessInterceptor)
        }
    }

    @Provides
    @Singleton
    @Named("access")
    fun provideAccessOkHttpClient(
        settingsRepository: SettingsRepository,
        cloudflareAccessInterceptor: CloudflareAccessInterceptor,
        @Named("sharedConnectionPool") connectionPool: ConnectionPool,
    ): OkHttpClient = purposeScopedHttpClient(connectionPool) {
        addInterceptor(Interceptor { chain ->
            val request = chain.request()
            val response = chain.proceed(request)
            val authorization = request.header(JellyfinAuthHeader.HEADER_NAME)
            if (response.code == 401 && response.priorResponse == null && authorization != null &&
                request.tag(HeaderProfileBackend::class.java)?.id == HeaderProfileBackends.JELLYFIN
            ) {
                val origin = "${request.url.scheme}://${request.url.host}:${request.url.port}"
                runBlocking { settingsRepository.expireJellyfinSession(authorization, origin) }
            }
            response
        })
        addInterceptor(cloudflareAccessInterceptor)
        addNetworkInterceptor(cloudflareAccessInterceptor)
    }

    @Provides
    @Singleton
    @Named("image")
    fun provideImageOkHttpClient(
        settingsRepository: SettingsRepository,
        cloudflareAccessInterceptor: CloudflareAccessInterceptor,
        @Named("sharedConnectionPool") connectionPool: ConnectionPool,
    ): OkHttpClient {
        val jellyfinConfigRef = AtomicReference<JellyfinServerConfig?>(null)
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            settingsRepository.jellyfinSettings.collect { snapshot ->
                jellyfinConfigRef.set(snapshot.toServerConfig())
            }
        }
        return purposeScopedHttpClient(connectionPool) {
            addInterceptor(Interceptor { chain ->
                val request = chain.request()
                val config = jellyfinConfigRef.get() ?: runBlocking {
                    settingsRepository.jellyfinSettingsSnapshot().toServerConfig()
                }.also { jellyfinConfigRef.compareAndSet(null, it) }
                val baseUrl = config.normalizedUrl.toHttpUrlOrNull()
                val authenticated = if (
                    config.isReady &&
                    baseUrl != null &&
                    request.header(JellyfinAuthHeader.HEADER_NAME) == null
                ) {
                    val jellyfinOrigin = "${baseUrl.scheme}://${baseUrl.host}:${baseUrl.port}"
                    val requestOrigin = "${request.url.scheme}://${request.url.host}:${request.url.port}"
                    if (requestOrigin == jellyfinOrigin) {
                        request.newBuilder()
                            .header(JellyfinAuthHeader.HEADER_NAME, JellyfinAuthHeader.build(config))
                            .build()
                    } else {
                        request
                    }
                } else {
                    request
                }
                chain.proceed(authenticated)
            })
            // Preserve the existing image policy: Access is evaluated for the actual network URL.
            addNetworkInterceptor(cloudflareAccessInterceptor)
        }
    }

    @Provides
    @Singleton
    fun provideGson(): Gson {
        return SharedGson.instance
    }

    @Provides
    @Singleton
    fun provideRetrofit(okHttpClient: OkHttpClient, gson: Gson): Retrofit {
        return Retrofit.Builder()
            // ここはダミーの初期値（Interceptorで動的に書き換わるため何でもOK）
            .baseUrl("https://192-168-11-100.local.konomi.tv:7000")
            .client(okHttpClient.newBuilder()
                .addInterceptor(BackendApiResponseInterceptor())
                .build())
            .addConverterFactory(GsonConverterFactory.create(gson))
            .build()
    }

    @Provides
    @Singleton
    fun provideKonomiApi(retrofit: Retrofit): KonomiApi {
        return retrofit.create(KonomiApi::class.java)
    }

    @Provides
    @Singleton
    fun provideEpgStationApi(
        @Named("access") accessOkHttpClient: OkHttpClient,
        settingsRepository: SettingsRepository,
        gson: Gson,
    ): EpgStationApi {
        val client = accessOkHttpClient.newBuilder()
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .addInterceptor(Interceptor { chain ->
                val request = chain.request()
                val (ip, port) = runBlocking {
                    settingsRepository.epgStationIp.first() to settingsRepository.epgStationPort.first()
                }
                if (ip.isBlank()) {
                    throw IOException("EPGStation の接続先が設定されていません。")
                }
                val formatted = UrlBuilder.formatBaseUrl(ip, port, "http")
                val base = formatted.toHttpUrlOrNull()
                    ?: throw IOException("EPGStation の URL が不正です: $formatted")
                val urlBuilder = request.url.newBuilder()
                    .scheme(base.scheme)
                    .host(base.host)
                    .port(base.port)
                val baseSegments = base.encodedPathSegments.filter { it.isNotEmpty() }
                if (baseSegments.isNotEmpty()) {
                    val originalSegments = request.url.encodedPathSegments.filter { it.isNotEmpty() }
                    val combinedPath = "/" + (baseSegments + originalSegments).joinToString("/")
                    urlBuilder.encodedPath(combinedPath)
                }
                val snapshot = settingsRepository.awaitCloudflareAccessConfigurationBlocking()
                chain.proceed(
                    request.newBuilder()
                        .url(urlBuilder.build())
                        .tag(HeaderProfileBackend::class.java, HeaderProfileBackend(HeaderProfileBackends.EPGSTATION))
                        .tag(CloudflareAccessConfiguration::class.java, snapshot)
                        .build()
                )
            })
            .addInterceptor(BackendApiResponseInterceptor())
            .build()

        return Retrofit.Builder()
            .baseUrl("http://localhost:8888/")
            .client(client)
            .addConverterFactory(GsonConverterFactory.create(gson))
            .build()
            .create(EpgStationApi::class.java)
    }
}
