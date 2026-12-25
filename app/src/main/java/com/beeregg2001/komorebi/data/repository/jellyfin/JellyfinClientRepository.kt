package com.beeregg2001.komorebi.data.repository.jellyfin

import com.beeregg2001.komorebi.data.api.LiveSessionBackendTarget
import com.beeregg2001.komorebi.data.network.HeaderProfileBackend
import com.beeregg2001.komorebi.data.network.HeaderProfileBackends
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinApiException
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinAudioStreamInfo
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinAuthHeader
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinAuthResponse
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinAuthResult
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinAuthenticateRequest
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinChannelDto
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinChannelsResponse
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinCollectionType
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinDeviceProfile
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinErrorResponse
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinItemsResponse
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinAudioVariant
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinAudioVariantResponse
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinLyricLine
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinLyricsResponse
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinRubyCapabilities
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinRubyResponse
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinMediaStreamDto
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinPlaybackInfoRequest
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinPlaybackInfoResponse
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinPlaybackMethod
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinPlaybackProgressRequest
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinQueueItem
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinPlaybackStartRequest
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinPlaybackStopRequest
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinProgramDto
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinProgramsResponse
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinServerConfig
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinSubtitleStreamInfo
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinUserDataDto
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinUserViewDto
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinUserViewsResponse
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinVodItem
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinVodItemDto
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinVodPage
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinVodPlaybackInfo
import com.beeregg2001.komorebi.data.api.jellyfin.androidTvAudioDeviceProfile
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
import kotlinx.coroutines.CancellationException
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

private inline fun <T> runJellyfinRequest(block: () -> T): Result<T> =
    runCatching(block).onFailure { if (it is CancellationException) throw it }

@Singleton
class JellyfinClientRepository @Inject constructor(
    @dagger.hilt.android.qualifiers.ApplicationContext private val context: android.content.Context,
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
            throw JellyfinApiException(context.getString(com.beeregg2001.komorebi.R.string.jellyfin_username_missing))
        }

        val url = baseUrl.newBuilder()
            .addPathSegments("Users/AuthenticateByName")
            .build()

        val bodyJson = gson.toJson(JellyfinAuthenticateRequest(username = trimmedUser, password = password))
        val request = Request.Builder()
            .url(url)
            .tag(HeaderProfileBackend::class.java, HeaderProfileBackend(HeaderProfileBackends.JELLYFIN))
            .tag(LiveSessionBackendTarget::class.java, LiveSessionBackendTarget(baseUrl.toString().trimEnd('/')))
            .header("Accept", "application/json")
            .header(JellyfinAuthHeader.HEADER_NAME, JellyfinAuthHeader.build(deviceId = deviceId))
            .post(bodyJson.toRequestBody(JSON_MEDIA_TYPE))
            .build()

        val payload = executeJson<JellyfinAuthResponse>(request, authErrorMessage = context.getString(com.beeregg2001.komorebi.R.string.jellyfin_invalid_credentials))
        val accessToken = payload.accessToken?.takeIf { it.isNotBlank() }
            ?: throw JellyfinApiException(context.getString(com.beeregg2001.komorebi.R.string.jellyfin_auth_invalid_response))
        val userId = payload.user?.id?.takeIf { it.isNotBlank() }
            ?: throw JellyfinApiException(context.getString(com.beeregg2001.komorebi.R.string.jellyfin_auth_user_id_missing))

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
                ?: throw JellyfinApiException(context.getString(com.beeregg2001.komorebi.R.string.jellyfin_invalid_guide_response))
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
            throw JellyfinApiException(context.getString(com.beeregg2001.komorebi.R.string.jellyfin_invalid_channel_id))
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
            ?: throw JellyfinApiException(context.getString(com.beeregg2001.komorebi.R.string.jellyfin_no_live_stream))

        val rawStreamUrl = mediaSource.transcodingUrl?.takeIf { it.isNotBlank() }
            ?: mediaSource.directStreamUrl?.takeIf { it.isNotBlank() }
            ?: mediaSource.path?.takeIf { it.isNotBlank() }
            ?: throw JellyfinApiException(context.getString(com.beeregg2001.komorebi.R.string.jellyfin_playback_url_missing))

        val resolvedUrl = baseUrl.resolve(rawStreamUrl)
            ?: throw JellyfinApiException(context.getString(com.beeregg2001.komorebi.R.string.jellyfin_playback_url_resolve_failed))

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
    ): Result<List<JellyfinUserViewDto>> = runJellyfinRequest {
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

    suspend fun getRemoteItem(config: JellyfinServerConfig, itemId: String): Result<JellyfinVodItem> = runJellyfinRequest {
        val baseUrl = requireReadyConfig(config)
        val url = baseUrl.newBuilder()
            .addPathSegments("Users/${config.userId}/Items")
            .addPathSegment(itemId)
            .addQueryParameter("Fields", VOD_ITEM_FIELDS)
            .build()
        val item = executeJson<JellyfinVodItemDto>(authorizedRequestBuilder(url, baseUrl, config).get().build())
        requireNotNull(mapVodItem(item)) { context.getString(com.beeregg2001.komorebi.R.string.jellyfin_item_fetch_failed) }
    }

    suspend fun getRemoteItems(config: JellyfinServerConfig, itemIds: List<String>): Result<List<JellyfinVodItem>> = runJellyfinRequest {
        val baseUrl = requireReadyConfig(config)
        val uniqueIds = itemIds.distinct()
        val items = uniqueIds.chunked(200).flatMap { ids ->
            val url = baseUrl.newBuilder()
                .addPathSegments("Users/${config.userId}/Items")
                .addQueryParameter("Ids", ids.joinToString(","))
                .addQueryParameter("Fields", VOD_ITEM_FIELDS)
                .addQueryParameter("Recursive", "true")
                .addQueryParameter("Limit", ids.size.toString())
                .build()
            val response = executeJson<JellyfinItemsResponse>(authorizedRequestBuilder(url, baseUrl, config).get().build())
            response.items.orEmpty().mapNotNull(::mapVodItem)
        }.associateBy { it.id }
        itemIds.map { requireNotNull(items[it]) { context.getString(com.beeregg2001.komorebi.R.string.jellyfin_item_fetch_failed) } }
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
    ): Result<JellyfinVodPage> = runJellyfinRequest {
        queryUserItems(
            config = config,
            parentId = parentId,
            itemTypes = itemTypes,
            searchTerm = searchTerm,
            sortBy = sortBy,
            sortOrder = sortOrder,
            startIndex = startIndex,
            limit = limit,
        )
    }

    suspend fun getMusicItems(
        config: JellyfinServerConfig,
        parentId: String? = null,
        itemTypes: List<String> = listOf(JellyfinVodItem.TYPE_MUSIC_ALBUM),
        albumIds: List<String> = emptyList(),
        albumArtistIds: List<String> = emptyList(),
        artistIds: List<String> = emptyList(),
        favoritesOnly: Boolean = false,
        hasLyrics: Boolean? = null,
        searchTerm: String? = null,
        sortBy: String = "SortName",
        sortOrder: String = "Ascending",
        startIndex: Int = 0,
        limit: Int = 60,
    ): Result<JellyfinVodPage> = runJellyfinRequest {
        queryUserItems(
            config = config,
            parentId = parentId,
            itemTypes = itemTypes,
            albumIds = albumIds,
            albumArtistIds = albumArtistIds,
            artistIds = artistIds,
            filters = if (favoritesOnly) listOf("IsFavorite") else emptyList(),
            hasLyrics = hasLyrics,
            searchTerm = searchTerm,
            sortBy = sortBy,
            sortOrder = sortOrder,
            startIndex = startIndex,
            limit = limit,
        )
    }

    suspend fun getMusicAlbums(
        config: JellyfinServerConfig,
        parentId: String? = null,
        albumArtistId: String? = null,
        favoritesOnly: Boolean = false,
        searchTerm: String? = null,
        sortBy: String = "SortName",
        sortOrder: String = "Ascending",
        startIndex: Int = 0,
        limit: Int = 60,
    ): Result<JellyfinVodPage> = getMusicItems(
        config = config,
        parentId = parentId,
        itemTypes = listOf(JellyfinVodItem.TYPE_MUSIC_ALBUM),
        albumArtistIds = listOfNotNull(albumArtistId?.trim()?.takeIf { it.isNotEmpty() }),
        favoritesOnly = favoritesOnly,
        searchTerm = searchTerm,
        sortBy = sortBy,
        sortOrder = sortOrder,
        startIndex = startIndex,
        limit = limit,
    )

    suspend fun getMusicArtists(
        config: JellyfinServerConfig,
        parentId: String? = null,
        favoritesOnly: Boolean = false,
        searchTerm: String? = null,
        sortBy: String = "SortName",
        sortOrder: String = "Ascending",
        startIndex: Int = 0,
        limit: Int = 60,
    ): Result<JellyfinVodPage> = getMusicItems(
        config = config,
        parentId = parentId,
        itemTypes = listOf(JellyfinVodItem.TYPE_MUSIC_ARTIST),
        favoritesOnly = favoritesOnly,
        searchTerm = searchTerm,
        sortBy = sortBy,
        sortOrder = sortOrder,
        startIndex = startIndex,
        limit = limit,
    )

    suspend fun getMusicTracks(
        config: JellyfinServerConfig,
        parentId: String? = null,
        albumId: String? = null,
        artistId: String? = null,
        favoritesOnly: Boolean = false,
        hasLyrics: Boolean? = null,
        searchTerm: String? = null,
        sortBy: String = "SortName",
        sortOrder: String = "Ascending",
        startIndex: Int = 0,
        limit: Int = 60,
    ): Result<JellyfinVodPage> = getMusicItems(
        config = config,
        parentId = parentId,
        itemTypes = listOf(JellyfinVodItem.TYPE_AUDIO),
        albumIds = listOfNotNull(albumId?.trim()?.takeIf { it.isNotEmpty() }),
        artistIds = listOfNotNull(artistId?.trim()?.takeIf { it.isNotEmpty() }),
        favoritesOnly = favoritesOnly,
        hasLyrics = hasLyrics,
        searchTerm = searchTerm,
        sortBy = sortBy,
        sortOrder = sortOrder,
        startIndex = startIndex,
        limit = limit,
    )

    suspend fun getAudioVariant(config: JellyfinServerConfig, itemId: String, albumId: String): Result<JellyfinAudioVariant> = runCatching {
        val baseUrl = requireReadyConfig(config)
        val url = baseUrl.newBuilder().addPathSegments("HLrcLib/AudioVariant")
            .addQueryParameter("itemId", itemId)
            .addQueryParameter("albumId", albumId)
            .addQueryParameter("userId", config.userId)
            .build()
        val payload = executeJson<JellyfinAudioVariantResponse>(authorizedRequestBuilder(url, baseUrl, config).get().build())
        JellyfinAudioVariant(payload.instrumental, payload.item?.let(::mapVodItem))
    }

    suspend fun getLyricAudioItems(
        config: JellyfinServerConfig,
        parentId: String? = null,
        favoritesOnly: Boolean = false,
        searchTerm: String? = null,
        sortBy: String = "SortName",
        sortOrder: String = "Ascending",
        startIndex: Int = 0,
        limit: Int = 60,
    ): Result<JellyfinVodPage> = runJellyfinRequest {
        val baseUrl = requireReadyConfig(config)
        val urlBuilder = baseUrl.newBuilder()
            .addPathSegments("HLrcLib/LyricItems")
            .addQueryParameter("userId", config.userId)
            .addQueryParameter("favoritesOnly", favoritesOnly.toString())
            .addQueryParameter("sortBy", sortBy)
            .addQueryParameter("sortOrder", sortOrder)
            .addQueryParameter("startIndex", startIndex.coerceAtLeast(0).toString())
            .addQueryParameter("limit", limit.coerceIn(1, 500).toString())
        if (!parentId.isNullOrBlank()) {
            urlBuilder.addQueryParameter("parentId", parentId.trim())
        }
        if (!searchTerm.isNullOrBlank()) {
            urlBuilder.addQueryParameter("searchTerm", searchTerm.trim())
        }
        val request = authorizedRequestBuilder(urlBuilder.build(), baseUrl, config)
            .get()
            .build()
        val payload = executeJson<JellyfinItemsResponse>(request)
        val items = payload.items.orEmpty().mapNotNull(::mapVodItem)
        JellyfinVodPage(
            items = items,
            totalRecordCount = payload.totalRecordCount ?: items.size,
        )
    }

    suspend fun getPlaylists(
        config: JellyfinServerConfig,
        parentId: String? = null,
        searchTerm: String? = null,
        sortBy: String = "SortName",
        sortOrder: String = "Ascending",
        startIndex: Int = 0,
        limit: Int = 60,
    ): Result<JellyfinVodPage> = getMusicItems(
        config = config,
        parentId = parentId,
        itemTypes = listOf(JellyfinVodItem.TYPE_PLAYLIST),
        searchTerm = searchTerm,
        sortBy = sortBy,
        sortOrder = sortOrder,
        startIndex = startIndex,
        limit = limit,
    )

    suspend fun getAlbumTracks(
        config: JellyfinServerConfig,
        albumId: String,
        limit: Int = 200,
    ): Result<List<JellyfinVodItem>> = runCatching {
        val cleanAlbumId = albumId.trim()
        if (cleanAlbumId.isEmpty()) {
            throw JellyfinApiException(context.getString(com.beeregg2001.komorebi.R.string.jellyfin_invalid_album_id))
        }
        queryUserItems(
            config = config,
            itemTypes = listOf(JellyfinVodItem.TYPE_AUDIO),
            albumIds = listOf(cleanAlbumId),
            sortBy = "ParentIndexNumber,IndexNumber,SortName",
            sortOrder = "Ascending",
            limit = limit,
        ).items
    }

    suspend fun getArtistAlbums(
        config: JellyfinServerConfig,
        artistId: String,
        sortBy: String = "PremiereDate,SortName",
        sortOrder: String = "Descending",
        limit: Int = 100,
    ): Result<List<JellyfinVodItem>> = runCatching {
        val cleanArtistId = artistId.trim()
        if (cleanArtistId.isEmpty()) {
            throw JellyfinApiException(context.getString(com.beeregg2001.komorebi.R.string.jellyfin_invalid_artist_id))
        }
        queryUserItems(
            config = config,
            itemTypes = listOf(JellyfinVodItem.TYPE_MUSIC_ALBUM),
            albumArtistIds = listOf(cleanArtistId),
            sortBy = sortBy,
            sortOrder = sortOrder,
            limit = limit,
        ).items
    }

    suspend fun saveQueueAsPlaylist(config: JellyfinServerConfig, name: String, itemIds: List<String>): Result<Unit> = runCatching {
        val baseUrl = requireReadyConfig(config)
        val url = baseUrl.newBuilder().addPathSegment("Playlists").build()
        val payload = mapOf("Name" to name, "Ids" to itemIds, "UserId" to config.userId, "MediaType" to "Audio")
        val request = authorizedRequestBuilder(url, baseUrl, config)
            .post(gson.toJson(payload).toRequestBody(JSON_MEDIA_TYPE)).build()
        executeRaw(request)
        Unit
    }

    suspend fun getPlaylistItems(
        config: JellyfinServerConfig,
        playlistId: String,
        startIndex: Int = 0,
        limit: Int = 200,
    ): Result<List<JellyfinVodItem>> = runCatching {
        val baseUrl = requireReadyConfig(config)
        val cleanPlaylistId = playlistId.trim()
        if (cleanPlaylistId.isEmpty()) {
            throw JellyfinApiException(context.getString(com.beeregg2001.komorebi.R.string.jellyfin_invalid_playlist_id))
        }
        val url = baseUrl.newBuilder()
            .addPathSegments("Playlists/$cleanPlaylistId/Items")
            .addQueryParameter("UserId", config.userId)
            .addQueryParameter("Fields", VOD_ITEM_FIELDS)
            .addQueryParameter("EnableImages", "true")
            .addQueryParameter("EnableUserData", "true")
            .addQueryParameter("StartIndex", startIndex.coerceAtLeast(0).toString())
            .addQueryParameter("Limit", limit.coerceAtLeast(1).toString())
            .build()

        val request = authorizedRequestBuilder(url, baseUrl, config)
            .get()
            .build()

        val response = executeJson<JellyfinItemsResponse>(request)
        response.items.orEmpty().mapNotNull(::mapVodItem)
    }

    suspend fun getRecentlyPlayedAudio(
        config: JellyfinServerConfig,
        parentId: String? = null,
        limit: Int = 30,
    ): Result<List<JellyfinVodItem>> = runJellyfinRequest {
        queryUserItems(
            config = config,
            parentId = parentId,
            itemTypes = listOf(JellyfinVodItem.TYPE_AUDIO),
            filters = listOf("IsPlayed"),
            sortBy = "DatePlayed",
            sortOrder = "Descending",
            limit = limit,
        ).items
    }

    suspend fun getAudioLyrics(
        config: JellyfinServerConfig,
        itemId: String,
    ): Result<List<JellyfinLyricLine>> = runCatching {
        val baseUrl = requireReadyConfig(config)
        val cleanItemId = itemId.trim()
        if (cleanItemId.isEmpty()) {
            throw JellyfinApiException(context.getString(com.beeregg2001.komorebi.R.string.jellyfin_invalid_item_id))
        }
        val url = baseUrl.newBuilder()
            .addPathSegments("Audio/$cleanItemId/Lyrics")
            .build()

        val request = authorizedRequestBuilder(url, baseUrl, config)
            .get()
            .build()

        val rawBody = try {
            executeRaw(request)
        } catch (e: JellyfinApiException) {
            if (e.statusCode == 404) {
                return@runCatching emptyList()
            }
            throw e
        }
        if (rawBody.isBlank()) {
            return@runCatching emptyList()
        }
        val response = try {
            gson.fromJson(rawBody, JellyfinLyricsResponse::class.java)
        } catch (e: Exception) {
            throw JellyfinApiException(context.getString(com.beeregg2001.komorebi.R.string.jellyfin_lyrics_parse_failed), cause = e)
        } ?: return@runCatching emptyList()

        response.lyrics.orEmpty().mapNotNull { line ->
            line.text?.let { text ->
                JellyfinLyricLine(
                    startTicks = line.start,
                    text = text,
                )
            }
        }
    }

    suspend fun annotateLyrics(config: JellyfinServerConfig, lines: List<JellyfinLyricLine>): Result<List<JellyfinLyricLine>> = runCatching {
        val baseUrl = requireReadyConfig(config)
        val capabilityUrl = baseUrl.newBuilder().addPathSegments("HLrcLib/Capabilities").build()
        val capabilities = executeJson<JellyfinRubyCapabilities>(authorizedRequestBuilder(capabilityUrl, baseUrl, config).get().build())
        if (!capabilities.rubySupported) return@runCatching lines
        val rubyUrl = baseUrl.newBuilder().addPathSegments("HLrcLib/Ruby").build()
        lines.chunked(500).flatMap { batch ->
            val body = gson.toJson(mapOf("lines" to batch.map { it.text }, "mode" to "hiragana"))
            val request = authorizedRequestBuilder(rubyUrl, baseUrl, config)
                .post(body.toRequestBody(JSON_MEDIA_TYPE)).build()
            val ruby = executeJson<JellyfinRubyResponse>(request).lines
            require(ruby.size == batch.size) { context.getString(com.beeregg2001.komorebi.R.string.jellyfin_ruby_invalid_response) }
            batch.zip(ruby) { line, spans ->
                require(spans.joinToString("") { it.text } == line.text) { context.getString(com.beeregg2001.komorebi.R.string.jellyfin_ruby_mismatch) }
                line.copy(ruby = spans)
            }
        }
    }

    suspend fun setItemFavorite(
        config: JellyfinServerConfig,
        itemId: String,
        isFavorite: Boolean,
    ): Result<Boolean> = runCatching {
        val baseUrl = requireReadyConfig(config)
        val cleanItemId = itemId.trim()
        if (cleanItemId.isEmpty()) {
            throw JellyfinApiException(context.getString(com.beeregg2001.komorebi.R.string.jellyfin_invalid_item_id))
        }
        val url = baseUrl.newBuilder()
            .addPathSegments("Users/${config.userId}/FavoriteItems/$cleanItemId")
            .build()

        val builder = authorizedRequestBuilder(url, baseUrl, config)
        val request = if (isFavorite) {
            builder.post("".toRequestBody(null)).build()
        } else {
            builder.delete().build()
        }

        val rawBody = executeRaw(request)
        if (rawBody.isBlank()) {
            isFavorite
        } else {
            runCatching { gson.fromJson(rawBody, JellyfinUserDataDto::class.java)?.isFavorite }.getOrNull()
                ?: isFavorite
        }
    }

    private suspend fun queryUserItems(
        config: JellyfinServerConfig,
        parentId: String? = null,
        itemTypes: List<String> = emptyList(),
        albumIds: List<String> = emptyList(),
        albumArtistIds: List<String> = emptyList(),
        artistIds: List<String> = emptyList(),
        filters: List<String> = emptyList(),
        hasLyrics: Boolean? = null,
        searchTerm: String? = null,
        sortBy: String = "SortName",
        sortOrder: String = "Ascending",
        startIndex: Int = 0,
        limit: Int = 60,
    ): JellyfinVodPage {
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
        val cleanedAlbumIds = albumIds.map { it.trim() }.filter { it.isNotEmpty() }
        if (cleanedAlbumIds.isNotEmpty()) {
            urlBuilder.addQueryParameter("AlbumIds", cleanedAlbumIds.joinToString(","))
        }
        val cleanedAlbumArtistIds = albumArtistIds.map { it.trim() }.filter { it.isNotEmpty() }
        if (cleanedAlbumArtistIds.isNotEmpty()) {
            urlBuilder.addQueryParameter("AlbumArtistIds", cleanedAlbumArtistIds.joinToString(","))
        }
        val cleanedArtistIds = artistIds.map { it.trim() }.filter { it.isNotEmpty() }
        if (cleanedArtistIds.isNotEmpty()) {
            urlBuilder.addQueryParameter("ArtistIds", cleanedArtistIds.joinToString(","))
        }
        val cleanedFilters = filters.map { it.trim() }.filter { it.isNotEmpty() }
        if (cleanedFilters.isNotEmpty()) {
            urlBuilder.addQueryParameter("Filters", cleanedFilters.joinToString(","))
        }
        if (hasLyrics != null) {
            urlBuilder.addQueryParameter("HasLyrics", hasLyrics.toString())
        }
        if (!searchTerm.isNullOrBlank()) {
            urlBuilder.addQueryParameter("SearchTerm", searchTerm.trim())
        }

        val request = authorizedRequestBuilder(urlBuilder.build(), baseUrl, config)
            .get()
            .build()

        val response = executeJson<JellyfinItemsResponse>(request)
        val mapped = response.items.orEmpty().mapNotNull(::mapVodItem)
        return JellyfinVodPage(
            items = mapped,
            totalRecordCount = response.totalRecordCount ?: mapped.size,
        )
    }

    suspend fun getResumeItems(
        config: JellyfinServerConfig,
        limit: Int = 30,
    ): Result<List<JellyfinVodItem>> = runJellyfinRequest {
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
            throw JellyfinApiException(context.getString(com.beeregg2001.komorebi.R.string.jellyfin_invalid_series_id))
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
            throw JellyfinApiException(context.getString(com.beeregg2001.komorebi.R.string.jellyfin_invalid_series_id))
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
    ): Result<JellyfinVodPlaybackInfo> = resolvePlaybackInternal(
        config = config,
        itemId = itemId,
        startPositionTicks = startPositionTicks,
        deviceProfile = androidTvVodDeviceProfile(),
        staticStreamBasePath = "Videos",
        assumeTranscodeIsHls = true,
    )

    suspend fun resolveAudioPlayback(
        config: JellyfinServerConfig,
        itemId: String,
        startPositionTicks: Long = 0L,
    ): Result<JellyfinVodPlaybackInfo> = resolvePlaybackInternal(
        config = config,
        itemId = itemId,
        startPositionTicks = startPositionTicks,
        deviceProfile = androidTvAudioDeviceProfile(),
        staticStreamBasePath = "Audio",
        assumeTranscodeIsHls = false,
    )

    private suspend fun resolvePlaybackInternal(
        config: JellyfinServerConfig,
        itemId: String,
        startPositionTicks: Long,
        deviceProfile: JellyfinDeviceProfile,
        staticStreamBasePath: String,
        assumeTranscodeIsHls: Boolean,
    ): Result<JellyfinVodPlaybackInfo> = runCatching {
        val baseUrl = requireReadyConfig(config)
        val cleanItemId = itemId.trim()
        if (cleanItemId.isEmpty()) {
            throw JellyfinApiException(context.getString(com.beeregg2001.komorebi.R.string.jellyfin_invalid_item_id))
        }
        val safeStartTicks = startPositionTicks.coerceAtLeast(0L)
        val url = baseUrl.newBuilder()
            .addPathSegments("Items/$cleanItemId/PlaybackInfo")
            .addQueryParameter("UserId", config.userId)
            .addQueryParameter("StartTimeTicks", safeStartTicks.toString())
            .addQueryParameter("IsPlayback", "true")
            .addQueryParameter("AutoOpenLiveStream", "true")
            .build()

        val bodyJson = gson.toJson(JellyfinPlaybackInfoRequest(deviceProfile = deviceProfile))
        val request = authorizedRequestBuilder(url, baseUrl, config)
            .post(bodyJson.toRequestBody(JSON_MEDIA_TYPE))
            .build()

        val payload = try {
            executeJson<JellyfinPlaybackInfoResponse>(request)
        } catch (err: JellyfinApiException) {
            // Some Jellyfin builds (e.g. unprobed audio with empty MediaStreams) return HTTP 400
            // for POST PlaybackInfo with a DeviceProfile while GET PlaybackInfo succeeds.
            if (staticStreamBasePath == "Audio" && err.statusCode == 400) {
                val fallbackUrl = baseUrl.newBuilder()
                    .addPathSegments("Items/$cleanItemId/PlaybackInfo")
                    .addQueryParameter("UserId", config.userId)
                    .build()
                val fallbackRequest = authorizedRequestBuilder(fallbackUrl, baseUrl, config)
                    .get()
                    .build()
                executeJson<JellyfinPlaybackInfoResponse>(fallbackRequest)
            } else {
                throw err
            }
        }
        val mediaSource = payload.mediaSources?.firstOrNull()
            ?: throw JellyfinApiException(context.getString(com.beeregg2001.komorebi.R.string.jellyfin_no_media_source))

        val mediaSourceId = mediaSource.id?.takeIf { it.isNotBlank() } ?: cleanItemId
        val playSessionId = payload.playSessionId?.takeIf { it.isNotBlank() } ?: UUID.randomUUID().toString()

        val (rawStreamUrl, playMethod) = when {
            mediaSource.supportsDirectPlay == true && mediaSource.directStreamUrl.isNullOrBlank() && mediaSource.transcodingUrl.isNullOrBlank() -> {
                val directPath = "/$staticStreamBasePath/$cleanItemId/stream?Static=true&MediaSourceId=$mediaSourceId&PlaySessionId=$playSessionId"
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
                val directPath = "/$staticStreamBasePath/$cleanItemId/stream?Static=true&MediaSourceId=$mediaSourceId&PlaySessionId=$playSessionId"
                directPath to JellyfinPlaybackMethod.DIRECT_PLAY
            }
            else -> throw JellyfinApiException(context.getString(com.beeregg2001.komorebi.R.string.jellyfin_playback_url_missing))
        }

        val resolvedUrl = baseUrl.resolve(rawStreamUrl)
            ?: throw JellyfinApiException(context.getString(com.beeregg2001.komorebi.R.string.jellyfin_playback_url_resolve_failed))

        val resolvedPathLower = resolvedUrl.encodedPath.lowercase()
        val isHls = resolvedPathLower.contains(".m3u8") ||
            resolvedPathLower.contains("/hls/") ||
            (assumeTranscodeIsHls && playMethod == JellyfinPlaybackMethod.TRANSCODE)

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
                        ?: context.getString(com.beeregg2001.komorebi.R.string.jellyfin_audio_number, stream.index),
                    codec = stream.codec?.takeIf { it.isNotBlank() },
                    channels = stream.channels,
                    isDefault = stream.isDefault == true,
                    bitDepth = stream.bitDepth,
                    sampleRate = stream.sampleRate,
                    bitRate = stream.bitRate,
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
                        ?: context.getString(com.beeregg2001.komorebi.R.string.jellyfin_subtitle_number, stream.index),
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

    suspend fun syncSessionQueue(config: JellyfinServerConfig, queue: List<JellyfinQueueItem>): Result<Unit> = runCatching {
        val baseUrl = requireReadyConfig(config)
        val capabilitiesUrl = baseUrl.newBuilder().addPathSegments("HLrcLib/Capabilities").build()
        val capabilities = executeJson<JellyfinRubyCapabilities>(authorizedRequestBuilder(capabilitiesUrl, baseUrl, config).get().build())
        if (capabilities.sessionQueueSupported) {
            val url = baseUrl.newBuilder().addPathSegments("HLrcLib/SessionQueue").build()
            val request = authorizedRequestBuilder(url, baseUrl, config)
                .post(gson.toJson(queue).toRequestBody(JSON_MEDIA_TYPE)).build()
            executeRaw(request)
        }
        Unit
    }

    suspend fun reportPlaybackStarted(
        config: JellyfinServerConfig,
        itemId: String,
        mediaSourceId: String,
        playSessionId: String,
        positionTicks: Long,
        playMethod: JellyfinPlaybackMethod,
        isPaused: Boolean = false,
        queue: List<JellyfinQueueItem>? = null,
        playlistItemId: String? = null,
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
                nowPlayingQueue = queue,
                playlistItemId = playlistItemId,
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
        queue: List<JellyfinQueueItem>? = null,
        playlistItemId: String? = null,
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
                nowPlayingQueue = queue,
                playlistItemId = playlistItemId,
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
            .tag(HeaderProfileBackend::class.java, HeaderProfileBackend(HeaderProfileBackends.JELLYFIN))
            .tag(LiveSessionBackendTarget::class.java, LiveSessionBackendTarget(origin))
            .header("Accept", "application/json")
            .header(JellyfinAuthHeader.HEADER_NAME, JellyfinAuthHeader.build(config))
    }

    private suspend inline fun <reified T> executeJson(
        request: Request,
        authErrorMessage: String = context.getString(com.beeregg2001.komorebi.R.string.jellyfin_auth_failed),
    ): T {
        val body = executeRaw(request, authErrorMessage)
        return try {
            gson.fromJson(body, T::class.java)
                ?: throw JellyfinApiException(context.getString(com.beeregg2001.komorebi.R.string.jellyfin_empty_response))
        } catch (e: JellyfinApiException) {
            throw e
        } catch (e: Exception) {
            throw JellyfinApiException(context.getString(com.beeregg2001.komorebi.R.string.jellyfin_invalid_response), cause = e)
        }
    }

    private suspend fun executeRaw(
        request: Request,
        authErrorMessage: String = context.getString(com.beeregg2001.komorebi.R.string.jellyfin_auth_failed),
    ): String = suspendCancellableCoroutine { continuation ->
        val call = okHttpClient.newCall(request)
        continuation.invokeOnCancellation { call.cancel() }
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                if (!continuation.isActive) return
                continuation.resumeWithException(
                    JellyfinApiException(context.getString(com.beeregg2001.komorebi.R.string.jellyfin_connection_failed), cause = e),
                )
            }

            override fun onResponse(call: Call, response: Response) {
                response.use { res ->
                    val rawBody = res.body?.string().orEmpty()
                    if (!res.isSuccessful) {
                        val detail = parseErrorDetail(rawBody)
                        runCatching {
                            android.util.Log.w(
                                "JellyfinClient",
                                "HTTP ${res.code} ${request.method} ${request.url.encodedPath} body=${rawBody.take(400)}",
                            )
                        }
                        val message = when (res.code) {
                            401 -> if (request.header(JellyfinAuthHeader.HEADER_NAME)?.contains("Token=\"") == true)
                                context.getString(com.beeregg2001.komorebi.R.string.jellyfin_session_expired)
                            else authErrorMessage
                            403 -> authErrorMessage
                            else -> detail?.let { "Jellyfin API HTTP ${res.code}: $it" }
                                ?: context.getString(com.beeregg2001.komorebi.R.string.jellyfin_http_error, res.code)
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
        val fromJson = runCatching {
            val obj = gson.fromJson(rawBody, com.google.gson.JsonObject::class.java)
            listOf("Message", "message", "title", "error")
                .firstNotNullOfOrNull { key ->
                    obj.get(key)?.takeIf { it.isJsonPrimitive }?.asString?.trim()?.takeIf { it.isNotEmpty() }
                }
        }.getOrNull()
        if (fromJson != null) return fromJson
        val trimmed = rawBody.trim()
        return if (trimmed.length <= 200 && !trimmed.startsWith("<")) trimmed else null
    }

    private fun requireReadyConfig(config: JellyfinServerConfig): HttpUrl {
        if (!config.enabled) {
            throw JellyfinApiException(context.getString(com.beeregg2001.komorebi.R.string.jellyfin_disabled))
        }
        val baseUrl = parseBaseUrl(config.normalizedUrl)
        if (config.userId.isBlank() || config.accessToken.isBlank()) {
            throw JellyfinApiException(context.getString(com.beeregg2001.komorebi.R.string.jellyfin_missing_credentials))
        }
        return baseUrl
    }

    private fun parseBaseUrl(rawUrl: String): HttpUrl {
        val trimmed = rawUrl.trim().trimEnd('/')
        val parsed = trimmed.toHttpUrlOrNull()
            ?: throw JellyfinApiException(context.getString(com.beeregg2001.komorebi.R.string.jellyfin_invalid_server_url))
        if (parsed.scheme != "http" && parsed.scheme != "https") {
            throw JellyfinApiException(context.getString(com.beeregg2001.komorebi.R.string.jellyfin_invalid_url_scheme))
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
            name = dto.name?.takeIf { it.isNotBlank() } ?: context.getString(com.beeregg2001.komorebi.R.string.jellyfin_unnamed),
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
            title = dto.name?.takeIf { it.isNotBlank() } ?: context.getString(com.beeregg2001.komorebi.R.string.jellyfin_no_program_info),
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
            title = dto.name?.takeIf { it.isNotBlank() } ?: context.getString(com.beeregg2001.komorebi.R.string.jellyfin_no_program_info),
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
        val firstMediaSource = dto.mediaSources?.firstOrNull()
        val runTimeTicks = dto.runTimeTicks ?: firstMediaSource?.runTimeTicks
        val audioStreams = firstMediaSource?.mediaStreams
            .orEmpty()
            .filter { it.type.equals("Audio", ignoreCase = true) }
        val primaryAudioStream = audioStreams.firstOrNull { it.isDefault == true } ?: audioStreams.firstOrNull()
        val primaryImageTag = dto.imageTags?.get("Primary")?.trim()?.takeIf { it.isNotEmpty() }
        val hasOwnLogo = !dto.imageTags?.get("Logo").isNullOrBlank()
        val hasParentLogo = !dto.parentLogoImageTag.isNullOrBlank()
        val hasOwnBanner = !dto.imageTags?.get("Banner").isNullOrBlank()
        val hasOwnBackdrop = dto.backdropImageTags?.any { it.isNotBlank() } == true
        val resolvedLogoItemId = when {
            hasOwnLogo -> id
            hasParentLogo -> dto.parentLogoItemId?.takeIf { it.isNotBlank() }
                ?: dto.seriesId?.takeIf { it.isNotBlank() }
            else -> dto.seriesId?.takeIf { it.isNotBlank() }
        }
        return JellyfinVodItem(
            id = id,
            name = dto.name?.takeIf { it.isNotBlank() } ?: context.getString(com.beeregg2001.komorebi.R.string.jellyfin_unnamed),
            type = type,
            overview = dto.overview.orEmpty(),
            primaryImageAspectRatio = dto.primaryImageAspectRatio,
            hasPrimaryImage = primaryImageTag != null,
            hasBackdropImage = hasOwnBackdrop,
            hasLogoImage = hasOwnLogo || hasParentLogo,
            hasBannerImage = hasOwnBanner,
            logoItemId = resolvedLogoItemId,
            runTimeTicks = runTimeTicks,
            playbackPositionTicks = (dto.userData?.playbackPositionTicks ?: 0L).coerceAtLeast(0L),
            playedPercentage = dto.userData?.playedPercentage,
            played = dto.userData?.played == true,
            lastPlayedDate = dto.userData?.lastPlayedDate?.trim()?.takeIf { it.isNotEmpty() },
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
                ?: firstMediaSource?.path?.takeIf { it.isNotBlank() },
            artists = dto.artists.orEmpty().mapNotNull { it.trim().takeIf(String::isNotEmpty) },
            albumArtist = dto.albumArtist?.trim()?.takeIf { it.isNotEmpty() },
            albumId = dto.albumId?.trim()?.takeIf { it.isNotEmpty() },
            albumName = dto.album?.trim()?.takeIf { it.isNotEmpty() },
            isFavorite = dto.userData?.isFavorite == true,
            primaryImageTag = primaryImageTag,
            albumPrimaryImageTag = dto.albumPrimaryImageTag?.trim()?.takeIf { it.isNotEmpty() },
            audioCodec = primaryAudioStream?.codec?.trim()?.takeIf { it.isNotEmpty() },
            bitDepth = primaryAudioStream?.bitDepth,
            sampleRate = primaryAudioStream?.sampleRate,
            channels = primaryAudioStream?.channels,
            audioBitrate = primaryAudioStream?.bitRate ?: firstMediaSource?.bitrate?.toInt(),
            childCount = dto.childCount,
            hasLyrics = dto.hasLyrics == true,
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
            "Overview,PrimaryImageAspectRatio,MediaSources,Path,RunTimeTicks,UserData,SeriesName,SeasonName,IndexNumber,ParentIndexNumber,Artists,AlbumArtist,AlbumId,Album,ProductionYear,CommunityRating,ChildCount"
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
