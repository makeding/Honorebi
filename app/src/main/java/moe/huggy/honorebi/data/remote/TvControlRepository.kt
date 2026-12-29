package moe.huggy.honorebi.data.remote

import com.beeregg2001.komorebi.common.UrlBuilder
import com.beeregg2001.komorebi.data.SettingsRepository
import com.beeregg2001.komorebi.data.auth.HonomiSessionStore
import com.beeregg2001.komorebi.data.profile.ProfileRepository
import com.beeregg2001.komorebi.navigation.PlaybackOpenRequest
import com.beeregg2001.komorebi.navigation.PlaybackOpenSource
import java.io.IOException
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject

internal data class TvReceiver(
    val id: String,
    val name: String,
    val title: String,
    val subtitle: String,
    val playing: Boolean,
    val position: Double,
    val duration: Double,
    val seekable: Boolean,
    val volume: Boolean,
    val commands: Set<String>,
    val programme: PlaybackOpenRequest?,
)

internal class TvControlRepository @Inject constructor(
    private val settings: SettingsRepository,
    private val profiles: ProfileRepository,
    private val sessions: HonomiSessionStore,
    private val client: OkHttpClient,
) {
    private suspend fun endpoint() = UrlBuilder.formatBaseUrl(
        settings.konomiIp.first(), settings.konomiPort.first(), "https",
    ).toHttpUrl().newBuilder().addPathSegments("api/remote/devices")

    private fun request(builder: Request.Builder): JSONObject {
        check(!profiles.isProfileGateLocked.value)
        return client.newCall(builder.build()).execute().use { response ->
            if (!response.isSuccessful) throw IOException("HTTP " + response.code)
            JSONObject(response.body.string())
        }
    }

    suspend fun receivers(): List<TvReceiver> = withContext(Dispatchers.IO) {
        val ownId = sessions.remoteDeviceId()
        val devices = request(Request.Builder().url(endpoint().build())).getJSONArray("devices")
        buildList {
            for (i in 0 until devices.length()) {
                val device = devices.getJSONObject(i)
                val id = device.getString("device_id")
                if (id == ownId) continue
                val state = device.optJSONObject("state") ?: JSONObject()
                val supported = state.optJSONObject("capabilities")?.optJSONArray("commands")
                val commands = buildSet {
                    if (supported != null) for (j in 0 until supported.length()) add(supported.getString(j))
                }
                val position = state.optDouble("position_seconds", 0.0)
                val programme = when (state.optString("content_type")) {
                    "Live" -> state.optString("display_channel_id").takeIf { it.isNotBlank() }?.let {
                        PlaybackOpenRequest.Live(it, PlaybackOpenSource.Remote)
                    }
                    "Recorded" -> state.optInt("recorded_program_id").takeIf { it > 0 }?.let {
                        PlaybackOpenRequest.Recording(it, position, PlaybackOpenSource.Remote)
                    }
                    else -> null
                }
                add(TvReceiver(id, device.getString("device_name"), state.optString("title"),
                    state.optString("subtitle"), state.optBoolean("is_playing"), position,
                    state.optDouble("duration_seconds", 0.0), state.optBoolean("can_seek"),
                    state.optBoolean("can_adjust_volume"), commands, programme))
            }
        }
    }

    suspend fun command(device: TvReceiver, type: String, parameter: Pair<String, Any>? = null, seconds: Double? = null): String =
        withContext(Dispatchers.IO) {
            require(type in device.commands)
            val body = JSONObject().put("type", type)
            parameter?.let { body.put(it.first, it.second) }
            seconds?.let { body.put("position_seconds", it) }
            val url = endpoint().addPathSegment(device.id).addPathSegment("commands").build()
            request(Request.Builder().url(url).post(body.toString().toRequestBody("application/json".toMediaType())))
                .getString("command_id")
        }
}
