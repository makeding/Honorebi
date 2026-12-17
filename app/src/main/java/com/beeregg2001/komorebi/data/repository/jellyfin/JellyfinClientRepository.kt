package com.beeregg2001.komorebi.data.repository.jellyfin

import com.beeregg2001.komorebi.data.api.LiveSessionBackendTarget
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinApiException
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinAudioStreamInfo
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinAuthHeader
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinAuthResponse
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinAuthResult
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinAuthenticateRequest
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinChannelDto
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinChannelsResponse
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinCollectionType
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinErrorResponse
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinItemsResponse
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinMediaStreamDto
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinPlaybackInfoRequest
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinPlaybackInfoResponse
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinPlaybackMethod
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinPlaybackProgressRequest
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinPlaybackStartRequest
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinPlaybackStopRequest
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinProgramDto
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinProgramsResponse
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinServerConfig
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinSubtitleStreamInfo
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinUserViewDto
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinUserViewsResponse
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinVodItem
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinVodItemDto
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinVodPage
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinVodPlaybackInfo
import com.beeregg2001.komorebi.data.api.jellyfin.androidTvVodDeviceProfile
import com.beeregg2001.komorebi.data.model.Channel
import com.beeregg2001.komorebi.data.model.ChannelCapabilities
import com.beeregg2001.komorebi.data.model.EpgChannel
import com.beeregg2001.komorebi.data.model.EpgChannelWrapper
import com.beeregg2001.komorebi.data.model.EpgGenre
import com.beeregg2001.komorebi.data.model.EpgProgram
import com.beeregg2001.komorebi.data.model.Genre
import com.beeregg2001.komorebi.data.model.LiveStreamSessionResponse
import com.beeregg2001.komorebi.data.model.Program
import com.beeregg2001.komorebi.data.repository.LiveStreamSessionLease
import com.google.gson.Gson
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.io.IOException
import java.time.Instant
import java.time.OffsetDateTime
import java.util.UUID
import javax.inject.Inject
import javax.inject.Named
import javax.inject.Singleton
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

@Singleton
class JellyfinClientRepository @Inject constructor(
    @Named("access") private val okHttpClient: OkHttpClient,
    private val gson: Gson,
) {
    suspend fun authenticate(
        serverUrl: String,
        username: String,
        password: String,
        deviceId: String,
    ): Result<JellyfinAuthResult> = runCatching {
        val baseUrl = parseBaseUrl(serverUrl)
        val trimmedUser = username.trim()
        if (trimmedUser.isEmpty()) {
            throw JellyfinApiException("Jellyfin のユーザー名が入力されていません。")
        }

        val url = baseUrl.newBuilder()
            .addPathSegments("Users/AuthenticateByName")
            .build()

        val bodyJson = gson.toJson(JellyfinAuthenticateRequest(username = trimmedUser, password = password))
        val request = Request.Builder()
            .url(url)
            .tag(LiveSessionBackendTarget::class.java, LiveSessionBackendTarget(baseUrl.toString().trimEnd('/')))
            .header("Accept", "application/json")
            .header(JellyfinAuthHeader.HEADER_NAME, JellyfinAuthHeader.build(deviceId = deviceId))
            .post(bodyJson.toRequestBody(JSON_MEDIA_TYPE))
            .build()

        val payload = executeJson<JellyfinAuthResponse>(request, authErrorMessage = "Jellyfin のユーザー名またはパスワードが正しくありません。")
        val accessToken = payload.accessToken?.takeIf { it.isNotBlank() }
            ?: throw JellyfinApiException("Jellyfin の認証応答が不正です。")
        val userId = payload.user?.id?.takeIf { it.isNotBlank() }
            ?: throw JellyfinApiException("Jellyfin の認証応答にユーザー ID が含まれていません。")

        JellyfinAuthResult(
            userId = userId,
            username = payload.user.name?.takeIf { it.isNotBlank() } ?: trimmedUser,
            accessToken = accessToken,
            serverId = payload.serverId,
        )
    }

    suspend fun getChannels(
        config: JellyfinServerConfig,
        now: Instant = Instant.now(),
    ): Result<List<Channel>> = runCatching {
        val baseUrl = requireReadyConfig(config)
        val url = baseUrl.newBuilder()
            .addPathSegments("LiveTv/Channels")
            .addQueryParameter("UserId", config.userId)
            .addQueryParameter("EnableImages", "true")
            .addQueryParameter("EnableUserData", "false")
            .addQueryParameter("AddCurrentProgram", "true")
            .build()

        val request = authorizedRequestBuilder(url, baseUrl, config)
            .get()
            .build()

        val response = executeJson<JellyfinChannelsResponse>(request)
        val items = response.items.orEmpty()
        sortChannels(items).mapNotNull { dto -> mapChannel(dto, now) }
    }

    suspend fun getPrograms(
        config: JellyfinServerConfig,
        startTime: String,
        endTime: String? = null,
        channelId: String? = null,
    ): Result<List<EpgChannelWrapper>> = runCatching {
        val baseUrl = requireReadyConfig(config)
        val upstreamChannelId = channelId?.let(::stripChannelPrefix)?.takeIf { it.isNotBlank() }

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

            val request = authorizedRequestBuilder(urlBuilder.build(), baseUrl, config)
                .get()
                .build()

            val pageResponse = executeJson<JellyfinProgramsResponse>(request)
            val page = pageResponse.items
                ?: throw JellyfinApiException("Jellyfin の番組表応答が不正です。")
            collected.addAll(page)

            val total = pageResponse.totalRecordCount
            if (page.isEmpty() || (total != null && startIndex + page.size >= total)) {
                break
            }
            startIndex += page.size
        }

        val mappedPrograms = collected.mapNotNull(::mapEpgProgram)
        mappedPrograms
            .groupBy { it.channel_id }
            .map { (prefixedChannelId, programs) ->
                EpgChannelWrapper(
                    channel = EpgChannel(
                        id = prefixedChannelId,
                        display_channel_id = prefixedChannelId,
                        type = CHANNEL_TYPE_IPTV,
                        name = "",
                        is_watchable = true,
                        source = CHANNEL_SOURCE_JELLYFIN,
                        capabilities = JELLYFIN_CAPABILITIES,
                    ),
                    programs = programs.sortedWith(compareBy({ it.start_time }, { it.id })),
                )
            }
    }

    fun getChannelLogoUrl(
        config: JellyfinServerConfig,
        upstreamOrPrefixedChannelId: String,
    ): String {
        val baseUrl = config.normalizedUrl.toHttpUrlOrNull() ?: return ""
        val upstreamId = stripChannelPrefix(upstreamOrPrefixedChannelId)
        if (upstreamId.isBlank()) return ""

        return baseUrl.newBuilder()
            .addPathSegments("Items/$upstreamId/Images/Primary")
            .addQueryParameter("maxHeight", "256")
            .addQueryParameter("maxWidth", "256")
            .build()
            .toString()
    }

    suspend fun openLiveStream(
        config: JellyfinServerConfig,
        upstreamOrPrefixedChannelId: String,
    ): LiveStreamSessionLease {
        val baseUrl = requireReadyConfig(config)
        val upstreamId = stripChannelPrefix(upstreamOrPrefixedChannelId)
        if (upstreamId.isBlank()) {
            throw JellyfinApiException("Jellyfin のチャンネル ID が不正です。")
        }

        val url = baseUrl.newBuilder()
            .addPathSegments("Items/$upstreamId/PlaybackInfo")
            .addQueryParameter("UserId", config.userId)
            .addQueryParameter("StartTimeTicks", "0")
            .addQueryParameter("IsPlayback", "true")
            .addQueryParameter("AutoOpenLiveStream", "true")
            .build()

        val bodyJson = gson.toJson(JellyfinPlaybackInfoRequest())
        val request = authorizedRequestBuilder(url, baseUrl, config)
            .post(bodyJson.toRequestBody(JSON_MEDIA_TYPE))
            .build()

        val payload = executeJson<JellyfinPlaybackInfoResponse>(request)
        val mediaSource = payload.mediaSources?.firstOrNull()
            ?: throw JellyfinApiException("Jellyfin が再生可能な Live TV ストリームを返しませんでした。")

        val rawStreamUrl = mediaSource.transcodingUrl?.takeIf { it.isNotBlank() }
            ?: mediaSource.directStreamUrl?.takeIf { it.isNotBlank() }
            ?: mediaSource.path?.takeIf { it.isNotBlank() }
            ?: throw JellyfinApiException("Jellyfin の再生 URL を取得できませんでした。")

        val resolvedUrl = baseUrl.resolve(rawStreamUrl)
            ?: throw JellyfinApiException("Jellyfin の再生 URL を解決できませんでした。")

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

    suspend fun getUserViews(
        config: JellyfinServerConfig,
        includeSkippedInPhase1: Boolean = false,
    ): Result<List<JellyfinUserViewDto>> = runCatching {
        val baseUrl = requireReadyConfig(config)
        val url = baseUrl.newBuilder()
            .addPathSegments("Users/${config.userId}/Views")
            .build()

        val request = authorizedRequestBuilder(url, baseUrl, config)
            .get()
            .build()

        val response = executeJson<JellyfinUserViewsResponse>(request)
        val views = response.items.orEmpty()
        if (includeSkippedInPhase1) {
            views
        } else {
            views.filter { JellyfinCollectionType.isSupportedInPhase1(it.collectionType) }
        }
    }

    suspend fun getVodItems(
        config: JellyfinServerConfig,
        parentId: String? = null,
        itemTypes: List<String> = listOf("Movie", "Series", "Video"),
        searchTerm: String? = null,
        sortBy: String = "SortName",
        sortOrder: String = "Ascending",
        startIndex: Int = 0,
        limit: Int = 60,
    ): Result<JellyfinVodPage> = runCatching {
        val baseUrl = requireReadyConfig(config)
        val urlBuilder = baseUrl.newBuilder()
            .addPathSegments("Users/${config.userId}/Items")
            .addQueryParameter("Fields", VOD_ITEM_FIELDS)
            .addQueryParameter("Recursive", "true")
            .addQueryParameter("EnableImages", "true")
            .addQueryParameter("EnableUserData", "true")
            .addQueryParameter("SortBy", sortBy)
            .addQueryParameter("SortOrder", sortOrder)
            .addQueryParameter("StartIndex", startIndex.coerceAtLeast(0).toString())
            .addQueryParameter("Limit", limit.coerceAtLeast(1).toString())

        if (!parentId.isNullOrBlank()) {
            urlBuilder.addQueryParameter("ParentId", parentId.trim())
        }
        val cleanedTypes = itemTypes.map { it.trim() }.filter { it.isNotEmpty() }
        if (cleanedTypes.isNotEmpty()) {
            urlBuilder.addQueryParameter("IncludeItemTypes", cleanedTypes.joinToString(","))
        }
        if (!searchTerm.isNullOrBlank()) {
            urlBuilder.addQueryParameter("SearchTerm", searchTerm.trim())
        }

        val request = authorizedRequestBuilder(urlBuilder.build(), baseUrl, config)
            .get()
            .build()

        val response = executeJson<JellyfinItemsResponse>(request)
        val mapped = response.items.orEmpty().mapNotNull(::mapVodItem)
        JellyfinVodPage(
            items = mapped,
            totalRecordCount = response.totalRecordCount ?: mapped.size,
        )
    }

    suspend fun getResumeItems(
        config: JellyfinServerConfig,
        limit: Int = 30,
    ): Result<List<JellyfinVodItem>> = runCatching {
        val baseUrl = requireReadyConfig(config)
        val url = baseUrl.newBuilder()
            .addPathSegments("Users/${config.userId}/Items/Resume")
            .addQueryParameter("MediaTypes", "Video")
            .addQueryParameter("Fields", VOD_ITEM_FIELDS)
            .addQueryParameter("EnableImages", "true")
            .addQueryParameter("EnableUserData", "true")
            .addQueryParameter("Limit", limit.coerceAtLeast(1).toString())
            .build()

        val request = authorizedRequestBuilder(url, baseUrl, config)
            .get()
            .build()

        val response = executeJson<JellyfinItemsResponse>(request)
        response.items.orEmpty().mapNotNull(::mapVodItem)
    }

    suspend fun getLatestItems(
        config: JellyfinServerConfig,
        parentId: String? = null,
        limit: Int = 30,
    ): Result<List<JellyfinVodItem>> = runCatching {
        val baseUrl = requireReadyConfig(config)
        val urlBuilder = baseUrl.newBuilder()
            .addPathSegments("Users/${config.userId}/Items/Latest")
            .addQueryParameter("Fields", VOD_ITEM_FIELDS)
            .addQueryParameter("EnableImages", "true")
            .addQueryParameter("EnableUserData", "true")
            .addQueryParameter("Limit", limit.coerceAtLeast(1).toString())

        if (!parentId.isNullOrBlank()) {
            urlBuilder.addQueryParameter("ParentId", parentId.trim())
        }

        val request = authorizedRequestBuilder(urlBuilder.build(), baseUrl, config)
            .get()
            .build()

        val items = executeJson<Array<JellyfinVodItemDto>>(request)
        items.mapNotNull(::mapVodItem)
    }

    suspend fun getSeasons(
        config: JellyfinServerConfig,
        seriesId: String,
    ): Result<List<JellyfinVodItem>> = runCatching {
        val baseUrl = requireReadyConfig(config)
        val cleanSeriesId = seriesId.trim()
        if (cleanSeriesId.isEmpty()) {
            throw JellyfinApiException("Jellyfin のシリーズ ID が不正です。")
        }
        val url = baseUrl.newBuilder()
            .addPathSegments("Shows/$cleanSeriesId/Seasons")
            .addQueryParameter("UserId", config.userId)
            .addQueryParameter("Fields", VOD_ITEM_FIELDS)
            .addQueryParameter("EnableImages", "true")
            .addQueryParameter("EnableUserData", "true")
            .build()

        val request = authorizedRequestBuilder(url, baseUrl, config)
            .get()
            .build()

        val response = executeJson<JellyfinItemsResponse>(request)
        response.items.orEmpty().mapNotNull(::mapVodItem)
    }

    suspend fun getEpisodes(
        config: JellyfinServerConfig,
        seriesId: String,
        seasonId: String? = null,
    ): Result<List<JellyfinVodItem>> = runCatching {
        val baseUrl = requireReadyConfig(config)
        val cleanSeriesId = seriesId.trim()
        if (cleanSeriesId.isEmpty()) {
            throw JellyfinApiException("Jellyfin のシリーズ ID が不正です。")
        }
        val urlBuilder = baseUrl.newBuilder()
            .addPathSegments("Shows/$cleanSeriesId/Episodes")
            .addQueryParameter("UserId", config.userId)
            .addQueryParameter("Fields", VOD_ITEM_FIELDS)
            .addQueryParameter("EnableImages", "true")
            .addQueryParameter("EnableUserData", "true")

        if (!seasonId.isNullOrBlank()) {
            urlBuilder.addQueryParameter("SeasonId", seasonId.trim())
        }

        val request = authorizedRequestBuilder(urlBuilder.build(), baseUrl, config)
            .get()
            .build()

        val response = executeJson<JellyfinItemsResponse>(request)
        response.items.orEmpty().mapNotNull(::mapVodItem)
    }

    suspend fun resolveVodPlayback(
        config: JellyfinServerConfig,
        itemId: String,
        startPositionTicks: Long = 0L,
    ): Result<JellyfinVodPlaybackInfo> = runCatching {
        val baseUrl = requireReadyConfig(config)
        val cleanItemId = itemId.trim()
        if (cleanItemId.isEmpty()) {
            throw JellyfinApiException("Jellyfin のアイテム ID が不正です。")
        }
        val safeStartTicks = startPositionTicks.coerceAtLeast(0L)
        val url = baseUrl.newBuilder()
            .addPathSegments("Items/$cleanItemId/PlaybackInfo")
            .addQueryParameter("UserId", config.userId)
            .addQueryParameter("StartTimeTicks", safeStartTicks.toString())
            .addQueryParameter("IsPlayback", "true")
            .addQueryParameter("AutoOpenLiveStream", "true")
            .build()

        val bodyJson = gson.toJson(JellyfinPlaybackInfoRequest(deviceProfile = androidTvVodDeviceProfile()))
        val request = authorizedRequestBuilder(url, baseUrl, config)
            .post(bodyJson.toRequestBody(JSON_MEDIA_TYPE))
            .build()

        val payload = executeJson<JellyfinPlaybackInfoResponse>(request)
        val mediaSource = payload.mediaSources?.firstOrNull()
            ?: throw JellyfinApiException("Jellyfin が再生可能なメディアソースを返しませんでした。")

        val mediaSourceId = mediaSource.id?.takeIf { it.isNotBlank() } ?: cleanItemId
        val playSessionId = payload.playSessionId?.takeIf { it.isNotBlank() } ?: UUID.randomUUID().toString()

        val (rawStreamUrl, playMethod) = when {
            mediaSource.supportsDirectPlay == true && mediaSource.directStreamUrl.isNullOrBlank() && mediaSource.transcodingUrl.isNullOrBlank() -> {
                val directPath = "/Videos/$cleanItemId/stream?Static=true&MediaSourceId=$mediaSourceId&PlaySessionId=$playSessionId"
                directPath to JellyfinPlaybackMethod.DIRECT_PLAY
            }
            mediaSource.supportsDirectPlay == true && !mediaSource.directStreamUrl.isNullOrBlank() -> {
                mediaSource.directStreamUrl to JellyfinPlaybackMethod.DIRECT_PLAY
            }
            mediaSource.supportsDirectStream == true && !mediaSource.directStreamUrl.isNullOrBlank() -> {
                mediaSource.directStreamUrl to JellyfinPlaybackMethod.DIRECT_STREAM
            }
            !mediaSource.transcodingUrl.isNullOrBlank() -> {
                mediaSource.transcodingUrl to JellyfinPlaybackMethod.TRANSCODE
            }
            !mediaSource.directStreamUrl.isNullOrBlank() -> {
                mediaSource.directStreamUrl to JellyfinPlaybackMethod.DIRECT_STREAM
            }
            mediaSource.supportsDirectPlay == true -> {
                val directPath = "/Videos/$cleanItemId/stream?Static=true&MediaSourceId=$mediaSourceId&PlaySessionId=$playSessionId"
                directPath to JellyfinPlaybackMethod.DIRECT_PLAY
            }
            else -> throw JellyfinApiException("Jellyfin の再生 URL を取得できませんでした。")
        }

        val resolvedUrl = baseUrl.resolve(rawStreamUrl)
            ?: throw JellyfinApiException("Jellyfin の再生 URL を解決できませんでした。")

        val isHls = playMethod == JellyfinPlaybackMethod.TRANSCODE ||
            resolvedUrl.encodedPath.lowercase().contains(".m3u8")

        val streams = mediaSource.mediaStreams.orEmpty()
        val audioStreams = streams
            .filter { it.type.equals("Audio", ignoreCase = true) && it.index != null }
            .map { stream ->
                JellyfinAudioStreamInfo(
                    index = stream.index!!,
                    language = stream.language?.takeIf { it.isNotBlank() },
                    displayTitle = stream.displayTitle?.takeIf { it.isNotBlank() }
                        ?: stream.title?.takeIf { it.isNotBlank() }
                        ?: stream.language?.takeIf { it.isNotBlank() }
                        ?: "音声 ${stream.index}",
                    codec = stream.codec?.takeIf { it.isNotBlank() },
                    channels = stream.channels,
                    isDefault = stream.isDefault == true,
                )
            }

        val subtitleStreams = streams
            .filter { it.type.equals("Subtitle", ignoreCase = true) && it.index != null }
            .map { stream ->
                val extUrl = resolveSubtitleStreamUrl(baseUrl, cleanItemId, mediaSourceId, stream)
                JellyfinSubtitleStreamInfo(
                    index = stream.index!!,
                    language = stream.language?.takeIf { it.isNotBlank() },
                    displayTitle = stream.displayTitle?.takeIf { it.isNotBlank() }
                        ?: stream.title?.takeIf { it.isNotBlank() }
                        ?: stream.language?.takeIf { it.isNotBlank() }
                        ?: "字幕 ${stream.index}",
                    codec = stream.codec?.takeIf { it.isNotBlank() },
                    isDefault = stream.isDefault == true,
                    isForced = stream.isForced == true,
                    isExternal = stream.isExternal == true || extUrl != null,
                    externalUrl = extUrl,
                )
            }

        JellyfinVodPlaybackInfo(
            itemId = cleanItemId,
            streamUrl = resolvedUrl.toString(),
            mediaSourceId = mediaSourceId,
            playSessionId = playSessionId,
            isDirectPlay = playMethod == JellyfinPlaybackMethod.DIRECT_PLAY,
            playMethod = playMethod,
            isHls = isHls,
            audioStreams = audioStreams,
            subtitleStreams = subtitleStreams,
        )
    }

    suspend fun reportPlaybackStarted(
        config: JellyfinServerConfig,
        itemId: String,
        mediaSourceId: String,
        playSessionId: String,
        positionTicks: Long,
        playMethod: JellyfinPlaybackMethod,
        isPaused: Boolean = false,
    ): Result<Unit> = runCatching {
        val baseUrl = requireReadyConfig(config)
        val url = baseUrl.newBuilder()
            .addPathSegments("Sessions/Playing")
            .build()
        val bodyJson = gson.toJson(
            JellyfinPlaybackStartRequest(
                itemId = itemId,
                mediaSourceId = mediaSourceId,
                playSessionId = playSessionId,
                positionTicks = positionTicks.coerceAtLeast(0L),
                playMethod = playMethod.apiValue,
                isPaused = isPaused,
            ),
        )
        val request = authorizedRequestBuilder(url, baseUrl, config)
            .post(bodyJson.toRequestBody(JSON_MEDIA_TYPE))
            .build()
        executeRaw(request)
        Unit
    }

    suspend fun reportPlaybackProgress(
        config: JellyfinServerConfig,
        itemId: String,
        mediaSourceId: String,
        playSessionId: String,
        positionTicks: Long,
        isPaused: Boolean,
        playMethod: JellyfinPlaybackMethod,
    ): Result<Unit> = runCatching {
        val baseUrl = requireReadyConfig(config)
        val url = baseUrl.newBuilder()
            .addPathSegments("Sessions/Playing/Progress")
            .build()
        val bodyJson = gson.toJson(
            JellyfinPlaybackProgressRequest(
                itemId = itemId,
                mediaSourceId = mediaSourceId,
                playSessionId = playSessionId,
                positionTicks = positionTicks.coerceAtLeast(0L),
                isPaused = isPaused,
                playMethod = playMethod.apiValue,
                eventName = if (isPaused) "Pause" else "TimeUpdate",
            ),
        )
        val request = authorizedRequestBuilder(url, baseUrl, config)
            .post(bodyJson.toRequestBody(JSON_MEDIA_TYPE))
            .build()
        executeRaw(request)
        Unit
    }

    suspend fun reportPlaybackStopped(
        config: JellyfinServerConfig,
        itemId: String,
        mediaSourceId: String,
        playSessionId: String,
        positionTicks: Long,
    ): Result<Unit> = runCatching {
        val baseUrl = requireReadyConfig(config)
        val url = baseUrl.newBuilder()
            .addPathSegments("Sessions/Playing/Stopped")
            .build()
        val bodyJson = gson.toJson(
            JellyfinPlaybackStopRequest(
                itemId = itemId,
                mediaSourceId = mediaSourceId,
                playSessionId = playSessionId,
                positionTicks = positionTicks.coerceAtLeast(0L),
            ),
        )
        val request = authorizedRequestBuilder(url, baseUrl, config)
            .post(bodyJson.toRequestBody(JSON_MEDIA_TYPE))
            .build()
        executeRaw(request)
        Unit
    }

    fun getItemImageUrl(
        config: JellyfinServerConfig,
        itemId: String,
        imageType: String = "Primary",
        maxWidth: Int = 480,
        maxHeight: Int = 720,
    ): String {
        val baseUrl = config.normalizedUrl.toHttpUrlOrNull() ?: return ""
        val cleanId = itemId.trim()
        if (cleanId.isBlank()) return ""
        val cleanType = imageType.trim().ifBlank { "Primary" }

        return baseUrl.newBuilder()
            .addPathSegments("Items/$cleanId/Images/$cleanType")
            .addQueryParameter("maxWidth", maxWidth.coerceAtLeast(1).toString())
            .addQueryParameter("maxHeight", maxHeight.coerceAtLeast(1).toString())
            .build()
            .toString()
    }

    private suspend fun closeLiveStreamQuietly(
        config: JellyfinServerConfig,
        baseUrl: HttpUrl,
        liveStreamId: String,
    ) {
        val url = baseUrl.newBuilder()
            .addPathSegments("LiveStreams/Close")
            .addQueryParameter("liveStreamId", liveStreamId)
            .build()

        val request = authorizedRequestBuilder(url, baseUrl, config)
            .post("".toRequestBody(null))
            .build()

        runCatching { executeRaw(request) }
    }

    private fun authorizedRequestBuilder(
        url: HttpUrl,
        baseUrl: HttpUrl,
        config: JellyfinServerConfig,
    ): Request.Builder {
        val origin = "${baseUrl.scheme}://${baseUrl.host}:${baseUrl.port}"
        return Request.Builder()
            .url(url)
            .tag(LiveSessionBackendTarget::class.java, LiveSessionBackendTarget(origin))
            .header("Accept", "application/json")
            .header(JellyfinAuthHeader.HEADER_NAME, JellyfinAuthHeader.build(config))
    }

    private suspend inline fun <reified T> executeJson(
        request: Request,
        authErrorMessage: String = "Jellyfin の認証に失敗しました。",
    ): T {
        val body = executeRaw(request, authErrorMessage)
        return try {
            gson.fromJson(body, T::class.java)
                ?: throw JellyfinApiException("Jellyfin の応答が空です。")
        } catch (e: JellyfinApiException) {
            throw e
        } catch (e: Exception) {
            throw JellyfinApiException("Jellyfin の応答解析に失敗しました。", cause = e)
        }
    }

    private suspend fun executeRaw(
        request: Request,
        authErrorMessage: String = "Jellyfin の認証に失敗しました。",
    ): String = suspendCancellableCoroutine { continuation ->
        val call = okHttpClient.newCall(request)
        continuation.invokeOnCancellation { call.cancel() }
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                if (!continuation.isActive) return
                continuation.resumeWithException(
                    JellyfinApiException("Jellyfin に接続できません。URL とサーバーの状態を確認してください。", cause = e),
                )
            }

            override fun onResponse(call: Call, response: Response) {
                response.use { res ->
                    val rawBody = res.body?.string().orEmpty()
                    if (!res.isSuccessful) {
                        val message = when (res.code) {
                            401, 403 -> authErrorMessage
                            else -> parseErrorDetail(rawBody)
                                ?: "Jellyfin API が HTTP ${res.code} を返しました。"
                        }
                        if (continuation.isActive) {
                            continuation.resumeWithException(
                                JellyfinApiException(message, statusCode = res.code),
                            )
                        }
                        return
                    }
                    if (continuation.isActive) {
                        continuation.resume(rawBody)
                    }
                }
            }
        })
    }

    private fun parseErrorDetail(rawBody: String): String? {
        if (rawBody.isBlank()) return null
        return runCatching {
            gson.fromJson(rawBody, JellyfinErrorResponse::class.java)?.message?.trim()?.takeIf { it.isNotEmpty() }
        }.getOrNull()
    }

    private fun requireReadyConfig(config: JellyfinServerConfig): HttpUrl {
        if (!config.enabled) {
            throw JellyfinApiException("Jellyfin 連携が設定で無効になっています。")
        }
        val baseUrl = parseBaseUrl(config.normalizedUrl)
        if (config.userId.isBlank() || config.accessToken.isBlank()) {
            throw JellyfinApiException("Jellyfin の認証情報が設定されていません。")
        }
        return baseUrl
    }

    private fun parseBaseUrl(rawUrl: String): HttpUrl {
        val trimmed = rawUrl.trim().trimEnd('/')
        val parsed = trimmed.toHttpUrlOrNull()
            ?: throw JellyfinApiException("Jellyfin のサーバー URL が不正です。")
        if (parsed.scheme != "http" && parsed.scheme != "https") {
            throw JellyfinApiException("Jellyfin のサーバー URL は http または https である必要があります。")
        }
        return parsed
    }

    private fun mapChannel(dto: JellyfinChannelDto, now: Instant): Channel? {
        val upstreamId = dto.id?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val prefixedId = "$JELLYFIN_ID_PREFIX$upstreamId"
        val current = dto.currentProgram?.let(::mapProgram)
        val validPresent = if (current != null && isProgramActiveAt(dto.currentProgram, upstreamId, now)) {
            current
        } else {
            null
        }

        return Channel(
            id = prefixedId,
            displayChannelId = prefixedId,
            name = dto.name?.takeIf { it.isNotBlank() } ?: "名称未設定",
            channelNumber = dto.number?.takeIf { it.isNotBlank() }
                ?: dto.sortName?.takeIf { it.isNotBlank() }
                ?: "--",
            type = CHANNEL_TYPE_IPTV,
            isWatchable = true,
            is_subchannel = false,
            isDisplay = true,
            programPresent = validPresent,
            programFollowing = null,
            source = CHANNEL_SOURCE_JELLYFIN,
            capabilities = JELLYFIN_CAPABILITIES,
        )
    }

    private fun isProgramActiveAt(
        dto: JellyfinProgramDto,
        expectedUpstreamChannelId: String,
        now: Instant,
    ): Boolean {
        val channelId = dto.channelId?.trim()
        if (channelId != null && channelId != expectedUpstreamChannelId) return false
        val start = parseInstant(dto.startDate) ?: return false
        val end = parseInstant(dto.endDate) ?: return false
        return !now.isBefore(start) && now.isBefore(end)
    }

    private fun mapProgram(dto: JellyfinProgramDto): Program? {
        val programId = dto.id?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val startInstant = parseInstant(dto.startDate) ?: return null
        val endInstant = parseInstant(dto.endDate) ?: return null
        if (!endInstant.isAfter(startInstant)) return null

        val durationSeconds = ((endInstant.toEpochMilli() - startInstant.toEpochMilli()) / 1000L)
            .coerceIn(0L, Int.MAX_VALUE.toLong())
            .toInt()
        val genres = dto.genres.orEmpty()
            .filter { it.isNotBlank() }
            .map { Genre(major = it, middle = "") }

        return Program(
            id = "$JELLYFIN_ID_PREFIX$programId",
            title = dto.name?.takeIf { it.isNotBlank() } ?: "番組情報なし",
            description = dto.overview.orEmpty(),
            detail = null,
            startTime = dto.startDate!!,
            endTime = dto.endDate!!,
            duration = durationSeconds,
            genres = genres,
            source = CHANNEL_SOURCE_JELLYFIN,
        )
    }

    private fun mapEpgProgram(dto: JellyfinProgramDto): EpgProgram? {
        val programId = dto.id?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val channelId = dto.channelId?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val startInstant = parseInstant(dto.startDate) ?: return null
        val endInstant = parseInstant(dto.endDate) ?: return null
        if (!endInstant.isAfter(startInstant)) return null

        val durationSeconds = ((endInstant.toEpochMilli() - startInstant.toEpochMilli()) / 1000L)
            .coerceIn(0L, Int.MAX_VALUE.toLong())
            .toInt()
        val genres = dto.genres.orEmpty()
            .filter { it.isNotBlank() }
            .map { EpgGenre(major = it, middle = "") }

        val prefixedChannelId = "$JELLYFIN_ID_PREFIX$channelId"
        return EpgProgram(
            id = "$JELLYFIN_ID_PREFIX$programId",
            channel_id = prefixedChannelId,
            title = dto.name?.takeIf { it.isNotBlank() } ?: "番組情報なし",
            description = dto.overview.orEmpty(),
            detail = null,
            start_time = dto.startDate!!,
            end_time = dto.endDate!!,
            duration = durationSeconds,
            is_free = true,
            genres = genres,
            video_type = null,
            audio_type = null,
            audio_sampling_rate = null,
            source = CHANNEL_SOURCE_JELLYFIN,
        )
    }

    private fun mapVodItem(dto: JellyfinVodItemDto): JellyfinVodItem? {
        val id = dto.id?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val type = dto.type?.trim()?.takeIf { it.isNotEmpty() } ?: JellyfinVodItem.TYPE_VIDEO
        val runTimeTicks = dto.runTimeTicks
            ?: dto.mediaSources?.firstOrNull()?.runTimeTicks
        val hasOwnLogo = !dto.imageTags?.get("Logo").isNullOrBlank()
        val hasParentLogo = !dto.parentLogoImageTag.isNullOrBlank()
        val hasOwnBanner = !dto.imageTags?.get("Banner").isNullOrBlank()
        val resolvedLogoItemId = when {
            hasOwnLogo -> id
            hasParentLogo -> dto.parentLogoItemId?.takeIf { it.isNotBlank() }
                ?: dto.seriesId?.takeIf { it.isNotBlank() }
            else -> dto.seriesId?.takeIf { it.isNotBlank() }
        }
        return JellyfinVodItem(
            id = id,
            name = dto.name?.takeIf { it.isNotBlank() } ?: "名称未設定",
            type = type,
            overview = dto.overview.orEmpty(),
            primaryImageAspectRatio = dto.primaryImageAspectRatio,
            hasPrimaryImage = !dto.imageTags?.get("Primary").isNullOrBlank(),
            hasLogoImage = hasOwnLogo || hasParentLogo,
            hasBannerImage = hasOwnBanner,
            logoItemId = resolvedLogoItemId,
            runTimeTicks = runTimeTicks,
            playbackPositionTicks = (dto.userData?.playbackPositionTicks ?: 0L).coerceAtLeast(0L),
            playedPercentage = dto.userData?.playedPercentage,
            played = dto.userData?.played == true,
            seriesId = dto.seriesId?.takeIf { it.isNotBlank() },
            seriesName = dto.seriesName?.takeIf { it.isNotBlank() },
            seasonId = dto.seasonId?.takeIf { it.isNotBlank() },
            seasonName = dto.seasonName?.takeIf { it.isNotBlank() },
            indexNumber = dto.indexNumber,
            parentIndexNumber = dto.parentIndexNumber,
            productionYear = dto.productionYear,
            communityRating = dto.communityRating,
            unplayedItemCount = dto.userData?.unplayedItemCount,
            path = dto.path?.takeIf { it.isNotBlank() }
                ?: dto.mediaSources?.firstOrNull()?.path?.takeIf { it.isNotBlank() },
        )
    }

    private fun resolveSubtitleStreamUrl(
        baseUrl: HttpUrl,
        itemId: String,
        mediaSourceId: String,
        stream: JellyfinMediaStreamDto,
    ): String? {
        val deliveryUrl = stream.deliveryUrl?.takeIf { it.isNotBlank() }
        if (deliveryUrl != null) {
            return baseUrl.resolve(deliveryUrl)?.toString()
        }
        val codecLower = stream.codec?.lowercase().orEmpty()
        val isExternalOrText = stream.isExternal == true ||
            stream.deliveryMethod.equals("External", ignoreCase = true) ||
            codecLower in EXTERNAL_SUBTITLE_CODECS
        if (!isExternalOrText) return null
        val index = stream.index ?: return null
        val extension = when (codecLower) {
            "ass", "ssa" -> "ass"
            "srt", "subrip" -> "srt"
            else -> "vtt"
        }
        return baseUrl.resolve("/Videos/$itemId/$mediaSourceId/Subtitles/$index/Stream.$extension")?.toString()
    }

    private fun parseInstant(raw: String?): Instant? {
        if (raw.isNullOrBlank()) return null
        return runCatching { OffsetDateTime.parse(raw).toInstant() }.getOrNull()
    }

    companion object {
        const val JELLYFIN_ID_PREFIX = "jellyfin-"
        const val CHANNEL_TYPE_IPTV = "IPTV"
        const val CHANNEL_SOURCE_JELLYFIN = "Jellyfin"
        private const val PROGRAM_PAGE_LIMIT = 1000
        private const val VOD_ITEM_FIELDS =
            "Overview,PrimaryImageAspectRatio,MediaSources,Path,RunTimeTicks,UserData,SeriesName,SeasonName,IndexNumber,ParentIndexNumber"
        private val EXTERNAL_SUBTITLE_CODECS = setOf("vtt", "webvtt", "srt", "subrip", "ass", "ssa")
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
        private val CCTV_PATTERN = Regex("""^CCTV-(\d+)(\+)?""")
        val JELLYFIN_CAPABILITIES = ChannelCapabilities(
            liveStream = true,
            liveStreamSession = true,
            dataBroadcasting = false,
            recording = false,
            remotePlayback = true,
        )

        fun stripChannelPrefix(channelId: String): String =
            channelId.trim().removePrefix(JELLYFIN_ID_PREFIX)

        /**
         * Sorts CCTV-N(+) channels numerically while keeping all other channels in their original positions.
         */
        fun sortChannels(channels: List<JellyfinChannelDto>): List<JellyfinChannelDto> {
            val cctvPositions = mutableListOf<Int>()
            val cctvChannels = mutableListOf<JellyfinChannelDto>()
            channels.forEachIndexed { index, channel ->
                val name = channel.name
                if (name != null && CCTV_PATTERN.containsMatchIn(name)) {
                    cctvPositions.add(index)
                    cctvChannels.add(channel)
                }
            }
            val sortedCctv = cctvChannels.sortedWith(
                compareBy(
                    { CCTV_PATTERN.find(it.name.orEmpty())?.groupValues?.get(1)?.toIntOrNull() ?: Int.MAX_VALUE },
                    { if (CCTV_PATTERN.find(it.name.orEmpty())?.groupValues?.get(2) == "+") 1 else 0 },
                ),
            )
            val result = channels.toMutableList()
            cctvPositions.forEachIndexed { idx, position ->
                result[position] = sortedCctv[idx]
            }
            return result
        }
    }
}
