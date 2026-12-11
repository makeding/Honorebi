package com.beeregg2001.komorebi.data.repository.mirakurun

import com.beeregg2001.komorebi.common.UrlBuilder
import com.beeregg2001.komorebi.data.SettingsRepository
import com.beeregg2001.komorebi.data.model.*
import com.beeregg2001.komorebi.data.repository.EpgProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import java.io.IOException
import java.time.Instant
import java.time.OffsetDateTime
import javax.inject.Inject
import javax.inject.Named
import javax.inject.Singleton

@Singleton
class MirakurunEpgRepository @Inject constructor(
    private val settings: SettingsRepository,
    @Named("access") private val client: OkHttpClient,
) : EpgProvider {
    private fun fetch(url: String): JSONArray = client.newCall(Request.Builder().url(url).build()).execute().use { response ->
        if (!response.isSuccessful) throw IOException("HTTP ${response.code}: $url")
        JSONArray(requireNotNull(response.body) { "Empty response: $url" }.string())
    }
    override suspend fun getEpgPrograms(startTime: String?, endTime: String?, channelType: String?): List<EpgChannelWrapper> = withContext(Dispatchers.IO) {
        val base = UrlBuilder.formatBaseUrl(settings.mirakurunIp.first(), settings.mirakurunPort.first(), "http")
        val services = fetch("$base/api/services")
        val programs = fetch("$base/api/programs")
        val start = startTime?.let { OffsetDateTime.parse(it).toInstant().toEpochMilli() }
        val end = endTime?.let { OffsetDateTime.parse(it).toInstant().toEpochMilli() }
        (0 until services.length()).map { services.getJSONObject(it) }.filter {
            channelType == null || it.getJSONObject("channel").getString("type") == channelType
        }.map { service ->
            val network = service.getInt("networkId")
            val sid = service.getInt("serviceId")
            val id = "mirakurun_${network}_${sid}"
            val type = service.getJSONObject("channel").getString("type")
            val channel = EpgChannel(id = id, display_channel_id = id, network_id = network, service_id = sid,
                channel_number = sid.toString(), type = type, name = service.getString("name"), is_watchable = true)
            val events = (0 until programs.length()).map { programs.getJSONObject(it) }.filter {
                it.getInt("networkId") == network && it.getInt("serviceId") == sid && !it.isNull("startAt") && !it.isNull("duration")
            }.mapNotNull { event ->
                val begin = event.getLong("startAt")
                val duration = event.getLong("duration")
                if ((start != null && begin + duration <= start) || (end != null && begin >= end)) return@mapNotNull null
                EpgProgram(id = event.getLong("id").toString(), channel_id = id, network_id = network, service_id = sid,
                    event_id = event.getInt("eventId"), title = event.optString("name"), description = event.optString("description"),
                    detail = event.optJSONObject("extended")?.let { details -> details.keys().asSequence().associateWith { details.getString(it) } },
                    start_time = Instant.ofEpochMilli(begin).toString(), end_time = Instant.ofEpochMilli(begin + duration).toString(),
                    duration = (duration / 1000).toInt(), is_free = event.optBoolean("isFree"), genres = null,
                    video_type = null, audio_type = null, audio_sampling_rate = null)
            }.sortedBy { it.start_time }
            EpgChannelWrapper(channel, events)
        }
    }

    override suspend fun getPinnedEpgPrograms(pinnedChannelIds: String): List<EpgChannelWrapper> {
        val ids = pinnedChannelIds.split(',').toSet()
        return getEpgPrograms().filter { it.channel.id in ids }
    }
}
