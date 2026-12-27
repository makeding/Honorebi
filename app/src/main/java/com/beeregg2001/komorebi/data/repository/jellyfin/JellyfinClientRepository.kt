package com.beeregg2001.komorebi.data.repository.jellyfin

import android.content.Context
import com.beeregg2001.komorebi.R
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinApiException
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinAudioVariant
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinAuthResponse
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinAuthResult
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinAuthenticateRequest
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinChannelDto
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinLyricLine
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinPlaybackMethod
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinQueueItem
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinServerConfig
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinUserViewDto
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinVodItem
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinVodPage
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinVodPlaybackInfo
import com.beeregg2001.komorebi.data.model.Channel
import com.beeregg2001.komorebi.data.model.ChannelCapabilities
import com.beeregg2001.komorebi.data.model.EpgChannelWrapper
import com.beeregg2001.komorebi.data.repository.LiveStreamSessionLease
import com.google.gson.Gson
import dagger.hilt.android.qualifiers.ApplicationContext
import okhttp3.OkHttpClient
import okhttp3.RequestBody.Companion.toRequestBody
import java.time.Instant
import javax.inject.Inject
import javax.inject.Named
import javax.inject.Singleton

@Singleton
class JellyfinClientRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    @Named("access") private val okHttpClient: OkHttpClient,
    private val gson: Gson,
) {
    private val httpClient = JellyfinHttpClient(context, okHttpClient, gson)
    private val mapper = JellyfinDtoMapper(context)
    private val liveTvService = JellyfinLiveTvService(context, httpClient, mapper, gson)
    private val vodService = JellyfinVodService(context, httpClient, mapper, gson)
    private val musicService = JellyfinMusicService(context, httpClient, mapper, vodService, gson)
    private val playbackService = JellyfinPlaybackService(context, httpClient, mapper, gson)

    suspend fun authenticate(
        serverUrl: String,
        username: String,
        password: String,
        deviceId: String,
    ): Result<JellyfinAuthResult> = runCatching {
        val baseUrl = httpClient.parseBaseUrl(serverUrl)
        val trimmedUser = username.trim()
        if (trimmedUser.isEmpty()) {
            throw JellyfinApiException(context.getString(R.string.jellyfin_username_missing))
        }

        val url = baseUrl.newBuilder()
            .addPathSegments("Users/AuthenticateByName")
            .build()

        val bodyJson = gson.toJson(JellyfinAuthenticateRequest(username = trimmedUser, password = password))
        val request = httpClient.unauthenticatedRequestBuilder(url, baseUrl, deviceId)
            .post(bodyJson.toRequestBody(JellyfinHttpClient.JSON_MEDIA_TYPE))
            .build()

        val payload = httpClient.executeJson<JellyfinAuthResponse>(
            request = request,
            authErrorMessage = context.getString(R.string.jellyfin_invalid_credentials),
        )
        val accessToken = payload.accessToken?.takeIf { it.isNotBlank() }
            ?: throw JellyfinApiException(context.getString(R.string.jellyfin_auth_invalid_response))
        val userId = payload.user?.id?.takeIf { it.isNotBlank() }
            ?: throw JellyfinApiException(context.getString(R.string.jellyfin_auth_user_id_missing))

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
    ): Result<List<Channel>> = liveTvService.getChannels(config, now)

    suspend fun getPrograms(
        config: JellyfinServerConfig,
        startTime: String,
        endTime: String? = null,
        channelId: String? = null,
    ): Result<List<EpgChannelWrapper>> = liveTvService.getPrograms(config, startTime, endTime, channelId)

    fun getChannelLogoUrl(
        config: JellyfinServerConfig,
        upstreamOrPrefixedChannelId: String,
    ): String = liveTvService.getChannelLogoUrl(config, upstreamOrPrefixedChannelId)

    suspend fun openLiveStream(
        config: JellyfinServerConfig,
        upstreamOrPrefixedChannelId: String,
    ): LiveStreamSessionLease = liveTvService.openLiveStream(config, upstreamOrPrefixedChannelId)

    suspend fun getUserViews(
        config: JellyfinServerConfig,
        includeSkippedInPhase1: Boolean = false,
    ): Result<List<JellyfinUserViewDto>> = vodService.getUserViews(config, includeSkippedInPhase1)

    suspend fun getRemoteItem(
        config: JellyfinServerConfig,
        itemId: String,
    ): Result<JellyfinVodItem> = vodService.getRemoteItem(config, itemId)

    suspend fun getRemoteItems(
        config: JellyfinServerConfig,
        itemIds: List<String>,
    ): Result<List<JellyfinVodItem>> = vodService.getRemoteItems(config, itemIds)

    suspend fun getVodItems(
        config: JellyfinServerConfig,
        parentId: String? = null,
        itemTypes: List<String> = listOf("Movie", "Series", "Video"),
        searchTerm: String? = null,
        sortBy: String = "SortName",
        sortOrder: String = "Ascending",
        startIndex: Int = 0,
        limit: Int = 60,
    ): Result<JellyfinVodPage> = vodService.getVodItems(
        config = config,
        parentId = parentId,
        itemTypes = itemTypes,
        searchTerm = searchTerm,
        sortBy = sortBy,
        sortOrder = sortOrder,
        startIndex = startIndex,
        limit = limit,
    )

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
    ): Result<JellyfinVodPage> = musicService.getMusicItems(
        config = config,
        parentId = parentId,
        itemTypes = itemTypes,
        albumIds = albumIds,
        albumArtistIds = albumArtistIds,
        artistIds = artistIds,
        favoritesOnly = favoritesOnly,
        hasLyrics = hasLyrics,
        searchTerm = searchTerm,
        sortBy = sortBy,
        sortOrder = sortOrder,
        startIndex = startIndex,
        limit = limit,
    )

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
    ): Result<JellyfinVodPage> = musicService.getMusicAlbums(
        config = config,
        parentId = parentId,
        albumArtistId = albumArtistId,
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
    ): Result<JellyfinVodPage> = musicService.getMusicArtists(
        config = config,
        parentId = parentId,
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
    ): Result<JellyfinVodPage> = musicService.getMusicTracks(
        config = config,
        parentId = parentId,
        albumId = albumId,
        artistId = artistId,
        favoritesOnly = favoritesOnly,
        hasLyrics = hasLyrics,
        searchTerm = searchTerm,
        sortBy = sortBy,
        sortOrder = sortOrder,
        startIndex = startIndex,
        limit = limit,
    )

    suspend fun getAudioVariant(
        config: JellyfinServerConfig,
        itemId: String,
        albumId: String,
    ): Result<JellyfinAudioVariant> = musicService.getAudioVariant(config, itemId, albumId)

    suspend fun getLyricAudioItems(
        config: JellyfinServerConfig,
        parentId: String? = null,
        favoritesOnly: Boolean = false,
        searchTerm: String? = null,
        sortBy: String = "SortName",
        sortOrder: String = "Ascending",
        startIndex: Int = 0,
        limit: Int = 60,
    ): Result<JellyfinVodPage> = musicService.getLyricAudioItems(
        config = config,
        parentId = parentId,
        favoritesOnly = favoritesOnly,
        searchTerm = searchTerm,
        sortBy = sortBy,
        sortOrder = sortOrder,
        startIndex = startIndex,
        limit = limit,
    )

    suspend fun getPlaylists(
        config: JellyfinServerConfig,
        parentId: String? = null,
        searchTerm: String? = null,
        sortBy: String = "SortName",
        sortOrder: String = "Ascending",
        startIndex: Int = 0,
        limit: Int = 60,
    ): Result<JellyfinVodPage> = musicService.getPlaylists(
        config = config,
        parentId = parentId,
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
    ): Result<List<JellyfinVodItem>> = musicService.getAlbumTracks(config, albumId, limit)

    suspend fun getArtistAlbums(
        config: JellyfinServerConfig,
        artistId: String,
        sortBy: String = "PremiereDate,SortName",
        sortOrder: String = "Descending",
        limit: Int = 100,
    ): Result<List<JellyfinVodItem>> = musicService.getArtistAlbums(config, artistId, sortBy, sortOrder, limit)

    suspend fun saveQueueAsPlaylist(
        config: JellyfinServerConfig,
        name: String,
        itemIds: List<String>,
    ): Result<Unit> = musicService.saveQueueAsPlaylist(config, name, itemIds)

    suspend fun getPlaylistItems(
        config: JellyfinServerConfig,
        playlistId: String,
        startIndex: Int = 0,
        limit: Int = 200,
    ): Result<List<JellyfinVodItem>> = musicService.getPlaylistItems(config, playlistId, startIndex, limit)

    suspend fun getRecentlyPlayedAudio(
        config: JellyfinServerConfig,
        parentId: String? = null,
        limit: Int = 30,
    ): Result<List<JellyfinVodItem>> = musicService.getRecentlyPlayedAudio(config, parentId, limit)

    suspend fun getAudioLyrics(
        config: JellyfinServerConfig,
        itemId: String,
    ): Result<List<JellyfinLyricLine>> = musicService.getAudioLyrics(config, itemId)

    suspend fun annotateLyrics(
        config: JellyfinServerConfig,
        lines: List<JellyfinLyricLine>,
    ): Result<List<JellyfinLyricLine>> = musicService.annotateLyrics(config, lines)

    suspend fun setItemFavorite(
        config: JellyfinServerConfig,
        itemId: String,
        isFavorite: Boolean,
    ): Result<Boolean> = vodService.setItemFavorite(config, itemId, isFavorite)

    suspend fun getResumeItems(
        config: JellyfinServerConfig,
        limit: Int = 30,
    ): Result<List<JellyfinVodItem>> = vodService.getResumeItems(config, limit)

    suspend fun getLatestItems(
        config: JellyfinServerConfig,
        parentId: String? = null,
        limit: Int = 30,
    ): Result<List<JellyfinVodItem>> = vodService.getLatestItems(config, parentId, limit)

    suspend fun getSeasons(
        config: JellyfinServerConfig,
        seriesId: String,
    ): Result<List<JellyfinVodItem>> = vodService.getSeasons(config, seriesId)

    suspend fun getEpisodes(
        config: JellyfinServerConfig,
        seriesId: String,
        seasonId: String? = null,
    ): Result<List<JellyfinVodItem>> = vodService.getEpisodes(config, seriesId, seasonId)

    suspend fun resolveVodPlayback(
        config: JellyfinServerConfig,
        itemId: String,
        startPositionTicks: Long = 0L,
    ): Result<JellyfinVodPlaybackInfo> = playbackService.resolveVodPlayback(config, itemId, startPositionTicks)

    suspend fun resolveAudioPlayback(
        config: JellyfinServerConfig,
        itemId: String,
        startPositionTicks: Long = 0L,
    ): Result<JellyfinVodPlaybackInfo> = playbackService.resolveAudioPlayback(config, itemId, startPositionTicks)

    suspend fun syncSessionQueue(
        config: JellyfinServerConfig,
        queue: List<JellyfinQueueItem>,
    ): Result<Unit> = playbackService.syncSessionQueue(config, queue)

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
    ): Result<Unit> = playbackService.reportPlaybackStarted(
        config = config,
        itemId = itemId,
        mediaSourceId = mediaSourceId,
        playSessionId = playSessionId,
        positionTicks = positionTicks,
        playMethod = playMethod,
        isPaused = isPaused,
        queue = queue,
        playlistItemId = playlistItemId,
    )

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
    ): Result<Unit> = playbackService.reportPlaybackProgress(
        config = config,
        itemId = itemId,
        mediaSourceId = mediaSourceId,
        playSessionId = playSessionId,
        positionTicks = positionTicks,
        isPaused = isPaused,
        playMethod = playMethod,
        queue = queue,
        playlistItemId = playlistItemId,
    )

    suspend fun reportPlaybackStopped(
        config: JellyfinServerConfig,
        itemId: String,
        mediaSourceId: String,
        playSessionId: String,
        positionTicks: Long,
    ): Result<Unit> = playbackService.reportPlaybackStopped(
        config = config,
        itemId = itemId,
        mediaSourceId = mediaSourceId,
        playSessionId = playSessionId,
        positionTicks = positionTicks,
    )

    fun getItemImageUrl(
        config: JellyfinServerConfig,
        itemId: String,
        imageType: String = "Primary",
        maxWidth: Int = 480,
        maxHeight: Int = 720,
    ): String = httpClient.getItemImageUrl(config, itemId, imageType, maxWidth, maxHeight)

    companion object {
        const val JELLYFIN_ID_PREFIX = JellyfinDtoMapper.JELLYFIN_ID_PREFIX
        const val CHANNEL_TYPE_IPTV = JellyfinDtoMapper.CHANNEL_TYPE_IPTV
        const val CHANNEL_SOURCE_JELLYFIN = JellyfinDtoMapper.CHANNEL_SOURCE_JELLYFIN
        val JELLYFIN_CAPABILITIES: ChannelCapabilities = JellyfinDtoMapper.JELLYFIN_CAPABILITIES

        fun stripChannelPrefix(channelId: String): String =
            JellyfinDtoMapper.stripChannelPrefix(channelId)

        /**
         * Sorts CCTV-N(+) channels numerically while keeping all other channels in their original positions.
         */
        fun sortChannels(channels: List<JellyfinChannelDto>): List<JellyfinChannelDto> =
            JellyfinDtoMapper.sortChannels(channels)
    }
}
