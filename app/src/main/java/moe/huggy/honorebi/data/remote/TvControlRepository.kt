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

internal data class TvSubtitleLanguage(
    val id: Int,
    val displayName: String,
)

internal data class TvChapter(
    val startSeconds: Double,
    val endSeconds: Double,
    val isCm: Boolean,
    val label: String,
)

internal data class TvInputChannel(
    val id: String,
    val label: String,
)

internal data class TvInputSource(
    val id: String,
    val label: String,
    val type: String,
    val connectionState: String,
    val selectable: Boolean,
    val selected: Boolean,
    val channels: List<TvInputChannel>,
)

internal data class TvReceiver(
    val id: String,
    val name: String,
    val contentType: String,
    val title: String,
    val subtitle: String,
    val playing: Boolean,
    val position: Double,
    val duration: Double,
    val seekable: Boolean,
    val isChasePlayback: Boolean,
    val volume: Boolean,
    val volumeControlMode: String,
    val volumeLevel: Int?,
    val isMuted: Boolean,
    val playbackRate: Float,
    val canChangeSpeed: Boolean,
    val cmSkipMode: String?,
    val chapters: List<TvChapter>,
    val isSubtitleEnabled: Boolean,
    val subtitleLanguageId: Int?,
    val subtitleLanguages: List<TvSubtitleLanguage>,
    val isDataBroadcastingAvailable: Boolean,
    val isDataBroadcastingActive: Boolean,
    val isKaraokeEnabled: Boolean,
    val isCommentEnabled: Boolean,
    val isLCropEnabled: Boolean,
    val isScreenOff: Boolean,
    val sleepTimerMode: String,
    val sleepTimerRemainingSeconds: Int?,
    val hasPrevious: Boolean,
    val hasNext: Boolean,
    val audioMode: String?,
    val inputSources: List<TvInputSource>,
    val commands: Set<String>,
    val programme: PlaybackOpenRequest?,
) {
    val isMediaActive: Boolean
        get() = contentType.isNotBlank() && contentType != "Idle" && contentType != "Input"
    val isVideoActive: Boolean
        get() = isMediaActive && contentType != "JellyfinAudio"
    val isTrackSkipMode: Boolean
        get() = contentType == "JellyfinAudio"
    val hasChapters: Boolean
        get() = chapters.isNotEmpty()
    val isInCmSection: Boolean
        get() = chapters.any { it.isCm && position >= it.startSeconds && position < it.endSeconds }
    val isDirectVolumeMode: Boolean
        get() = volumeControlMode.equals("Direct", ignoreCase = true) && "SetVolume" in commands && volumeLevel != null
}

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
                val contentType = state.optString("content_type", "Idle").ifBlank { "Idle" }
                val position = state.optDouble("position_seconds", 0.0).takeIf { it.isFinite() } ?: 0.0
                val duration = state.optDouble("duration_seconds", 0.0).takeIf { it.isFinite() } ?: 0.0
                val volumeLevel = if (state.has("volume_level") && !state.isNull("volume_level")) {
                    state.optInt("volume_level").coerceIn(0, 100)
                } else null
                val playbackRate = state.optDouble("playback_rate", 1.0)
                    .takeIf { it.isFinite() && it > 0.0 }?.toFloat() ?: 1f
                val subtitleLanguages = buildList {
                    val arr = state.optJSONArray("subtitle_languages") ?: return@buildList
                    for (j in 0 until arr.length()) {
                        val obj = arr.optJSONObject(j) ?: continue
                        val langName = obj.optString("display_name")
                        if (langName.isNotBlank()) add(TvSubtitleLanguage(obj.optInt("id"), langName))
                    }
                }
                val chapters = buildList {
                    val arr = state.optJSONArray("chapters") ?: return@buildList
                    for (j in 0 until arr.length()) {
                        val obj = arr.optJSONObject(j) ?: continue
                        add(
                            TvChapter(
                                startSeconds = obj.optDouble("start_seconds", 0.0),
                                endSeconds = obj.optDouble("end_seconds", 0.0),
                                isCm = obj.optBoolean("is_cm"),
                                label = obj.optString("label"),
                            ),
                        )
                    }
                }
                val inputSources = buildList {
                    val arr = state.optJSONArray("input_sources") ?: return@buildList
                    for (j in 0 until arr.length()) {
                        val obj = arr.optJSONObject(j) ?: continue
                        val sourceId = obj.optString("id")
                        val label = obj.optString("label")
                        if (sourceId.isBlank() || label.isBlank()) continue
                        val channels = buildList {
                            val chArr = obj.optJSONArray("channels") ?: return@buildList
                            for (k in 0 until chArr.length()) {
                                val ch = chArr.optJSONObject(k) ?: continue
                                val chId = ch.optString("id")
                                val chLabel = ch.optString("label")
                                if (chId.isNotBlank() && chLabel.isNotBlank()) add(TvInputChannel(chId, chLabel))
                            }
                        }
                        add(
                            TvInputSource(
                                id = sourceId,
                                label = label,
                                type = obj.optString("type", "Input"),
                                connectionState = obj.optString("connection_state", "Unknown"),
                                selectable = obj.optBoolean("selectable", true),
                                selected = obj.optBoolean("selected"),
                                channels = channels,
                            ),
                        )
                    }
                }
                val programme = when (contentType) {
                    "Live" -> state.optString("display_channel_id").takeIf { it.isNotBlank() }?.let {
                        PlaybackOpenRequest.Live(it, PlaybackOpenSource.Remote)
                    }
                    "Recorded" -> state.optInt("recorded_program_id").takeIf { it > 0 }?.let {
                        PlaybackOpenRequest.Recording(it, position, PlaybackOpenSource.Remote)
                    }
                    else -> null
                }
                add(
                    TvReceiver(
                        id = id,
                        name = device.getString("device_name"),
                        contentType = contentType,
                        title = state.optString("title").trim(),
                        subtitle = state.optString("subtitle").trim(),
                        playing = state.optBoolean("is_playing"),
                        position = position,
                        duration = duration,
                        seekable = state.optBoolean("can_seek"),
                        isChasePlayback = state.optBoolean("is_chase_playback"),
                        volume = state.optBoolean("can_adjust_volume"),
                        volumeControlMode = state.optString("volume_control_mode", "Direct").ifBlank { "Direct" },
                        volumeLevel = volumeLevel,
                        isMuted = state.optBoolean("is_muted"),
                        playbackRate = playbackRate,
                        canChangeSpeed = state.optBoolean("can_change_speed"),
                        cmSkipMode = state.optString("cm_skip_mode").takeIf { it.isNotBlank() },
                        chapters = chapters,
                        isSubtitleEnabled = state.optBoolean("is_subtitle_enabled"),
                        subtitleLanguageId = if (state.has("subtitle_language_id") && !state.isNull("subtitle_language_id")) {
                            state.optInt("subtitle_language_id")
                        } else null,
                        subtitleLanguages = subtitleLanguages,
                        isDataBroadcastingAvailable = state.optBoolean("is_data_broadcasting_available"),
                        isDataBroadcastingActive = state.optBoolean("is_data_broadcasting_active"),
                        isKaraokeEnabled = state.optBoolean("is_karaoke_enabled"),
                        isCommentEnabled = state.optBoolean("is_comment_enabled"),
                        isLCropEnabled = state.optBoolean("is_l_crop_enabled"),
                        isScreenOff = state.optBoolean("is_screen_off"),
                        sleepTimerMode = state.optString("sleep_timer_mode", "Off").ifBlank { "Off" },
                        sleepTimerRemainingSeconds = if (state.has("sleep_timer_remaining_seconds") && !state.isNull("sleep_timer_remaining_seconds")) {
                            state.optInt("sleep_timer_remaining_seconds")
                        } else null,
                        hasPrevious = state.optBoolean("has_previous", true),
                        hasNext = state.optBoolean("has_next", true),
                        audioMode = state.optString("audio_mode").takeIf { it.isNotBlank() },
                        inputSources = inputSources,
                        commands = commands,
                        programme = programme,
                    ),
                )
            }
        }
    }

    suspend fun command(device: TvReceiver, type: String, params: Map<String, Any> = emptyMap()): String =
        withContext(Dispatchers.IO) {
            require(type in device.commands)
            val body = JSONObject().put("type", type)
            params.forEach { (k, v) -> body.put(k, v) }
            val url = endpoint().addPathSegment(device.id).addPathSegment("commands").build()
            request(Request.Builder().url(url).post(body.toString().toRequestBody("application/json".toMediaType())))
                .getString("command_id")
        }
}
