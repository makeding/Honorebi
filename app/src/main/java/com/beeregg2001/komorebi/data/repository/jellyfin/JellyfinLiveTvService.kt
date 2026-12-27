package com.beeregg2001.komorebi.data.repository.jellyfin

import android.content.Context
import com.beeregg2001.komorebi.R
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinApiException
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinChannelsResponse
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinPlaybackInfoRequest
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinPlaybackInfoResponse
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinProgramDto
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinProgramsResponse
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinServerConfig
import com.beeregg2001.komorebi.data.model.Channel
import com.beeregg2001.komorebi.data.model.EpgChannel
import com.beeregg2001.komorebi.data.model.EpgChannelWrapper
import com.beeregg2001.komorebi.data.model.LiveStreamSessionResponse
import com.beeregg2001.komorebi.data.repository.LiveStreamSessionLease
import com.google.gson.Gson
import okhttp3.HttpUrl
import okhttp3.RequestBody.Companion.toRequestBody
import java.time.Instant
import java.util.UUID

internal class JellyfinLiveTvService(
    private val context: Context,
    private val httpClient: JellyfinHttpClient,
    private val mapper: JellyfinDtoMapper,
    private val gson: Gson,
) {
    suspend fun getChannels(
        config: JellyfinServerConfig,
        now: Instant = Instant.now(),
    ): Result<List<Channel>> = runJellyfinRequest {
        val baseUrl = httpClient.requireReadyConfig(config)
        val url = baseUrl.newBuilder()
            .addPathSegments("LiveTv/Channels")
            .addQueryParameter("UserId", config.userId)
            .addQueryParameter("EnableImages", "true")
            .addQueryParameter("EnableUserData", "false")
            .addQueryParameter("AddCurrentProgram", "true")
            .build()

        val request = httpClient.authorizedRequestBuilder(url, baseUrl, config)
            .get()
            .build()

        val response = httpClient.executeJson<JellyfinChannelsResponse>(request)
        val items = response.items.orEmpty()
        JellyfinDtoMapper.sortChannels(items).mapNotNull { dto -> mapper.mapChannel(dto, now) }
    }

    suspend fun getPrograms(
        config: JellyfinServerConfig,
        startTime: String,
        endTime: String? = null,
        channelId: String? = null,
    ): Result<List<EpgChannelWrapper>> = runJellyfinRequest {
        val baseUrl = httpClient.requireReadyConfig(config)
        val upstreamChannelId = channelId?.let(JellyfinDtoMapper::stripChannelPrefix)?.takeIf { it.isNotBlank() }

        val collected = mutableListOf<JellyfinProgramDto>()
        var startIndex = 0
        while (true) {
            val urlBuilder = baseUrl.newBuilder()
                .addPathSegments("LiveTv/Programs")
                .addQueryParameter("UserId", config.userId)
                .addQueryParameter("MinEndDate", startTime)
                .addQueryParameter("SortBy", "StartDate")
                .addQueryParameter("SortOrder", "Ascending")
                .addQueryParameter("EnableImages", "false")
                .addQueryParameter("EnableUserData", "false")
                .addQueryParameter("Limit", PROGRAM_PAGE_LIMIT.toString())
                .addQueryParameter("StartIndex", startIndex.toString())

            if (!endTime.isNullOrBlank()) {
                urlBuilder.addQueryParameter("MaxStartDate", endTime)
            }
            if (upstreamChannelId != null) {
                urlBuilder.addQueryParameter("ChannelIds", upstreamChannelId)
            }

            val request = httpClient.authorizedRequestBuilder(urlBuilder.build(), baseUrl, config)
                .get()
                .build()

            val pageResponse = httpClient.executeJson<JellyfinProgramsResponse>(request)
            val page = pageResponse.items
                ?: throw JellyfinApiException(context.getString(R.string.jellyfin_invalid_guide_response))
            collected.addAll(page)

            val total = pageResponse.totalRecordCount
            if (page.isEmpty() || (total != null && startIndex + page.size >= total)) {
                break
            }
            startIndex += page.size
        }

        val mappedPrograms = collected.mapNotNull(mapper::mapEpgProgram)
        mappedPrograms
            .groupBy { it.channel_id }
            .map { (prefixedChannelId, programs) ->
                EpgChannelWrapper(
                    channel = EpgChannel(
                        id = prefixedChannelId,
                        display_channel_id = prefixedChannelId,
                        type = JellyfinDtoMapper.CHANNEL_TYPE_IPTV,
                        name = "",
                        is_watchable = true,
                        source = JellyfinDtoMapper.CHANNEL_SOURCE_JELLYFIN,
                        capabilities = JellyfinDtoMapper.JELLYFIN_CAPABILITIES,
                    ),
                    programs = programs.sortedWith(compareBy({ it.start_time }, { it.id })),
                )
            }
    }

    fun getChannelLogoUrl(
        config: JellyfinServerConfig,
        upstreamOrPrefixedChannelId: String,
    ): String {
        val upstreamId = JellyfinDtoMapper.stripChannelPrefix(upstreamOrPrefixedChannelId)
        return httpClient.getChannelLogoUrl(config, upstreamId)
    }

    suspend fun openLiveStream(
        config: JellyfinServerConfig,
        upstreamOrPrefixedChannelId: String,
    ): LiveStreamSessionLease {
        val baseUrl = httpClient.requireReadyConfig(config)
        val upstreamId = JellyfinDtoMapper.stripChannelPrefix(upstreamOrPrefixedChannelId)
        if (upstreamId.isBlank()) {
            throw JellyfinApiException(context.getString(R.string.jellyfin_invalid_channel_id))
        }

        val url = baseUrl.newBuilder()
            .addPathSegments("Items/$upstreamId/PlaybackInfo")
            .addQueryParameter("UserId", config.userId)
            .addQueryParameter("StartTimeTicks", "0")
            .addQueryParameter("IsPlayback", "true")
            .addQueryParameter("AutoOpenLiveStream", "true")
            .build()

        val bodyJson = gson.toJson(JellyfinPlaybackInfoRequest())
        val request = httpClient.authorizedRequestBuilder(url, baseUrl, config)
            .post(bodyJson.toRequestBody(JellyfinHttpClient.JSON_MEDIA_TYPE))
            .build()

        val payload = httpClient.executeJson<JellyfinPlaybackInfoResponse>(request)
        val mediaSource = payload.mediaSources?.firstOrNull()
            ?: throw JellyfinApiException(context.getString(R.string.jellyfin_no_live_stream))

        val rawStreamUrl = mediaSource.transcodingUrl?.takeIf { it.isNotBlank() }
            ?: mediaSource.directStreamUrl?.takeIf { it.isNotBlank() }
            ?: mediaSource.path?.takeIf { it.isNotBlank() }
            ?: throw JellyfinApiException(context.getString(R.string.jellyfin_playback_url_missing))

        val resolvedUrl = baseUrl.resolve(rawStreamUrl)
            ?: throw JellyfinApiException(context.getString(R.string.jellyfin_playback_url_resolve_failed))

        val pathLower = resolvedUrl.encodedPath.lowercase()
        val streamType = if (pathLower.contains(".m3u8") || pathLower.contains("hls")) {
            "hls"
        } else {
            "mpegts"
        }

        val liveStreamId = mediaSource.liveStreamId?.takeIf { it.isNotBlank() }
        val leaseId = liveStreamId ?: payload.playSessionId?.takeIf { it.isNotBlank() } ?: UUID.randomUUID().toString()

        return LiveStreamSessionLease(
            response = LiveStreamSessionResponse(
                id = leaseId,
                streamUrl = resolvedUrl.toString(),
                streamType = streamType,
            ),
            release = {
                if (liveStreamId != null) {
                    closeLiveStreamQuietly(config, baseUrl, liveStreamId)
                }
            },
        )
    }

    internal suspend fun closeLiveStreamQuietly(
        config: JellyfinServerConfig,
        baseUrl: HttpUrl,
        liveStreamId: String,
    ) {
        val url = baseUrl.newBuilder()
            .addPathSegments("LiveStreams/Close")
            .addQueryParameter("liveStreamId", liveStreamId)
            .build()

        val request = httpClient.authorizedRequestBuilder(url, baseUrl, config)
            .post("".toRequestBody(null))
            .build()

        runCatching { httpClient.executeRaw(request) }
    }

    companion object {
        private const val PROGRAM_PAGE_LIMIT = 1000
    }
}
