package com.beeregg2001.komorebi.data.repository

import com.beeregg2001.komorebi.common.UrlBuilder
import com.beeregg2001.komorebi.data.SettingsRepository
import com.beeregg2001.komorebi.data.model.Channel
import com.beeregg2001.komorebi.data.model.ChannelApiResponse
import com.beeregg2001.komorebi.data.model.ChannelCapabilities
import com.beeregg2001.komorebi.data.model.Program
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import javax.inject.Inject
import javax.inject.Named
import javax.inject.Singleton
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi

@Singleton
@OptIn(UnstableApi::class)
class MirakurunLiveRepository @Inject constructor(
    private val settings: SettingsRepository,
    @Named("access") private val client: OkHttpClient,
) : LiveProvider {
    private suspend fun base(): String = UrlBuilder.formatBaseUrl(
        settings.mirakurunIp.first(), settings.mirakurunPort.first(), "http"
    )

    override suspend fun getChannels(): ChannelApiResponse = withContext(Dispatchers.IO) {
        val url = "${base()}/api/services"
        val services = client.newCall(Request.Builder().url(url).build()).execute().use { response ->
            if (!response.isSuccessful) throw java.io.IOException("HTTP ${response.code} ($url)")
            JSONArray(requireNotNull(response.body).string())
        }
        val programsUrl = "${base()}/api/programs"
        val programs = client.newCall(Request.Builder().url(programsUrl).build()).execute().use { response ->
            if (!response.isSuccessful) throw java.io.IOException("HTTP ${response.code} ($programsUrl)")
            JSONArray(requireNotNull(response.body).string())
        }
        val now = System.currentTimeMillis()
        val events = (0 until programs.length()).map { programs.getJSONObject(it) }
            .filter { !it.isNull("startAt") && !it.isNull("duration") }
            .groupBy { it.getLong("networkId") to it.getLong("serviceId") }
        fun mapProgram(event: JSONObject): Program {
            val start = event.getLong("startAt")
            val duration = event.getLong("duration")
            return Program(id = event.getLong("id").toString(), title = event.optString("name"),
                description = event.optString("description"),
                detail = event.optJSONObject("extended")?.let { d -> d.keys().asSequence().associateWith { d.getString(it) } },
                startTime = Instant.ofEpochMilli(start).toString(),
                endTime = Instant.ofEpochMilli(start + duration).toString(),
                duration = (duration / 1000).toInt(), genres = null,
                videoResolution = event.optJSONObject("video")?.optString("resolution"))
        }
        val channels = (0 until services.length()).map { i ->
            val service = services.getJSONObject(i)
            val network = service.getLong("networkId")
            val id = service.getLong("serviceId")
            val type = service.getJSONObject("channel").getString("type")
            val schedule = events[network to id].orEmpty().sortedBy { it.getLong("startAt") }
            val present = schedule.firstOrNull { it.getLong("startAt") <= now && now < it.getLong("startAt") + it.getLong("duration") }
            val following = schedule.firstOrNull { it.getLong("startAt") >= (present?.let { p -> p.getLong("startAt") + p.getLong("duration") } ?: now) }
            Channel(
                id = "mirakurun_${network}_${id}", displayChannelId = "${type.lowercase()}$id",
                name = service.getString("name"), channelNumber = id.toString(),
                networkId = network, serviceId = id, type = type,
                isWatchable = true, isDisplay = true, programPresent = present?.let(::mapProgram),
                programFollowing = following?.let(::mapProgram),
                remocon_Id = service.optInt("remoteControlKeyId"),
                capabilities = ChannelCapabilities(liveStream = true),
            )
        }
        ChannelApiResponse(terrestrial = channels.filter { it.type == "GR" },
            bs = channels.filter { it.type == "BS" }, cs = channels.filter { it.type == "CS" },
            bs4k = channels.filter { it.type == "BS4K" })
    }

    override suspend fun getLiveStreamUrl(channelId: String, quality: String, streamNumber: Int): String {
        val parts = channelId.split('_')
        return UrlBuilder.getMirakurunStreamUrl(settings.mirakurunIp.first(), settings.mirakurunPort.first(),
            parts[1].toLong(), parts[2].toLong())
    }

    override suspend fun getChannelLogoUrl(channelId: String): String {
        val parts = channelId.split('_')
        return UrlBuilder.getMirakurunLogoUrl(settings.mirakurunIp.first(), settings.mirakurunPort.first(),
            parts[1].toLong(), parts[2].toLong())
    }
}
