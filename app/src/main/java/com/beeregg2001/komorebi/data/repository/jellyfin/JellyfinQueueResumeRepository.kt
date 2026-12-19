package com.beeregg2001.komorebi.data.repository.jellyfin

import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinAuthHeader
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinServerConfig
import com.beeregg2001.komorebi.data.network.HeaderProfileBackend
import com.beeregg2001.komorebi.data.network.HeaderProfileBackends
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import javax.inject.Inject
import javax.inject.Named
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow

data class JellyfinQueueResume(val ids: List<String>, val index: Int, val positionMs: Long, val repeatMode: String, val shuffled: Boolean, val originalIds: List<String>)

@Singleton
class JellyfinQueueResumeRepository @Inject constructor(@Named("access") private val client: OkHttpClient) {
    private val mutex = Mutex()
    private val updates = Channel<Pair<JellyfinServerConfig, JellyfinQueueResume>>(Channel.CONFLATED)
    private val failuresMutable = MutableSharedFlow<String>(extraBufferCapacity = 1)
    val failures = failuresMutable.asSharedFlow()
    init {
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            for ((config, state) in updates) {
                try { write(config, state) } catch (error: Exception) {
                    failuresMutable.tryEmit("再生キューを保存できませんでした: ${error.message}")
                }
            }
        }
    }
    fun scheduleWrite(config: JellyfinServerConfig, state: JellyfinQueueResume) { updates.trySend(config to state) }

    private fun url(config: JellyfinServerConfig) = config.normalizedUrl.toHttpUrl().newBuilder()
        .addPathSegments("DisplayPreferences/honorebi-audio-queue")
        .addQueryParameter("userId", config.userId)
        .addQueryParameter("client", "HonorebiAudioQueue")
        .build()

    suspend fun read(config: JellyfinServerConfig): JellyfinQueueResume? = withContext(Dispatchers.IO) {
        val request = Request.Builder().url(url(config)).tag(HeaderProfileBackend::class.java, HeaderProfileBackend(HeaderProfileBackends.JELLYFIN)).header(JellyfinAuthHeader.HEADER_NAME, JellyfinAuthHeader.build(config)).build()
        client.newCall(request).execute().use { response ->
            check(response.isSuccessful) { "Jellyfin queue read HTTP ${response.code}" }
            val prefs = JSONObject(response.body!!.string()).getJSONObject("CustomPrefs")
            if (!prefs.has("queue")) return@withContext null
            val queue = JSONObject(prefs.getString("queue"))
            val ids = queue.getJSONArray("ids")
            val originalIds = queue.getJSONArray("originalIds")
            JellyfinQueueResume((0 until ids.length()).map(ids::getString), queue.getInt("index"), queue.getLong("positionMs"), queue.getString("repeatMode"), queue.getBoolean("shuffled"), (0 until originalIds.length()).map(originalIds::getString))
        }
    }

    suspend fun write(config: JellyfinServerConfig, state: JellyfinQueueResume) = mutex.withLock {
        withContext(Dispatchers.IO) {
            val endpoint = url(config)
            val request = Request.Builder().url(endpoint).tag(HeaderProfileBackend::class.java, HeaderProfileBackend(HeaderProfileBackends.JELLYFIN)).header(JellyfinAuthHeader.HEADER_NAME, JellyfinAuthHeader.build(config)).build()
            val preferences = client.newCall(request).execute().use { response ->
                check(response.isSuccessful) { "Jellyfin queue read HTTP ${response.code}" }
                JSONObject(response.body!!.string())
            }
            val queue = JSONObject().put("ids", org.json.JSONArray(state.ids)).put("index", state.index)
                .put("positionMs", state.positionMs).put("repeatMode", state.repeatMode).put("shuffled", state.shuffled).put("originalIds", org.json.JSONArray(state.originalIds))
            preferences.getJSONObject("CustomPrefs").put("queue", queue.toString())
            val update = request.newBuilder().post(preferences.toString().toRequestBody("application/json".toMediaType())).build()
            client.newCall(update).execute().use { response -> check(response.isSuccessful) { "Jellyfin queue write HTTP ${response.code}" } }
        }
    }
}
