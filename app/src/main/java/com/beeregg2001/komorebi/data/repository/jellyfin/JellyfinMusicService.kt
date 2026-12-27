package com.beeregg2001.komorebi.data.repository.jellyfin

import android.content.Context
import com.beeregg2001.komorebi.R
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinApiException
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinAudioVariant
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinAudioVariantResponse
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinItemsResponse
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinLyricLine
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinLyricsResponse
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinRubyCapabilities
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinRubyResponse
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinServerConfig
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinVodItem
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinVodPage
import com.google.gson.Gson
import okhttp3.RequestBody.Companion.toRequestBody

internal class JellyfinMusicService(
    private val context: Context,
    private val httpClient: JellyfinHttpClient,
    private val mapper: JellyfinDtoMapper,
    private val vodService: JellyfinVodService,
    private val gson: Gson,
) {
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
        vodService.queryUserItems(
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
        val baseUrl = httpClient.requireReadyConfig(config)
        val url = baseUrl.newBuilder().addPathSegments("HLrcLib/AudioVariant")
            .addQueryParameter("itemId", itemId)
            .addQueryParameter("albumId", albumId)
            .addQueryParameter("userId", config.userId)
            .build()
        val payload = httpClient.executeJson<JellyfinAudioVariantResponse>(
            httpClient.authorizedRequestBuilder(url, baseUrl, config).get().build(),
        )
        JellyfinAudioVariant(payload.instrumental, payload.item?.let(mapper::mapVodItem))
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
        val baseUrl = httpClient.requireReadyConfig(config)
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
        val request = httpClient.authorizedRequestBuilder(urlBuilder.build(), baseUrl, config)
            .get()
            .build()
        val payload = httpClient.executeJson<JellyfinItemsResponse>(request)
        val items = payload.items.orEmpty().mapNotNull(mapper::mapVodItem)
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
            throw JellyfinApiException(context.getString(R.string.jellyfin_invalid_album_id))
        }
        vodService.queryUserItems(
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
            throw JellyfinApiException(context.getString(R.string.jellyfin_invalid_artist_id))
        }
        vodService.queryUserItems(
            config = config,
            itemTypes = listOf(JellyfinVodItem.TYPE_MUSIC_ALBUM),
            albumArtistIds = listOf(cleanArtistId),
            sortBy = sortBy,
            sortOrder = sortOrder,
            limit = limit,
        ).items
    }

    suspend fun saveQueueAsPlaylist(config: JellyfinServerConfig, name: String, itemIds: List<String>): Result<Unit> = runCatching {
        val baseUrl = httpClient.requireReadyConfig(config)
        val url = baseUrl.newBuilder().addPathSegment("Playlists").build()
        val payload = mapOf("Name" to name, "Ids" to itemIds, "UserId" to config.userId, "MediaType" to "Audio")
        val request = httpClient.authorizedRequestBuilder(url, baseUrl, config)
            .post(gson.toJson(payload).toRequestBody(JellyfinHttpClient.JSON_MEDIA_TYPE))
            .build()
        httpClient.executeRaw(request)
        Unit
    }

    suspend fun getPlaylistItems(
        config: JellyfinServerConfig,
        playlistId: String,
        startIndex: Int = 0,
        limit: Int = 200,
    ): Result<List<JellyfinVodItem>> = runCatching {
        val baseUrl = httpClient.requireReadyConfig(config)
        val cleanPlaylistId = playlistId.trim()
        if (cleanPlaylistId.isEmpty()) {
            throw JellyfinApiException(context.getString(R.string.jellyfin_invalid_playlist_id))
        }
        val url = baseUrl.newBuilder()
            .addPathSegments("Playlists/$cleanPlaylistId/Items")
            .addQueryParameter("UserId", config.userId)
            .addQueryParameter("Fields", JellyfinDtoMapper.VOD_ITEM_FIELDS)
            .addQueryParameter("EnableImages", "true")
            .addQueryParameter("EnableUserData", "true")
            .addQueryParameter("StartIndex", startIndex.coerceAtLeast(0).toString())
            .addQueryParameter("Limit", limit.coerceAtLeast(1).toString())
            .build()

        val request = httpClient.authorizedRequestBuilder(url, baseUrl, config)
            .get()
            .build()

        val response = httpClient.executeJson<JellyfinItemsResponse>(request)
        response.items.orEmpty().mapNotNull(mapper::mapVodItem)
    }

    suspend fun getRecentlyPlayedAudio(
        config: JellyfinServerConfig,
        parentId: String? = null,
        limit: Int = 30,
    ): Result<List<JellyfinVodItem>> = runJellyfinRequest {
        vodService.queryUserItems(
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
        val baseUrl = httpClient.requireReadyConfig(config)
        val cleanItemId = itemId.trim()
        if (cleanItemId.isEmpty()) {
            throw JellyfinApiException(context.getString(R.string.jellyfin_invalid_item_id))
        }
        val url = baseUrl.newBuilder()
            .addPathSegments("Audio/$cleanItemId/Lyrics")
            .build()

        val request = httpClient.authorizedRequestBuilder(url, baseUrl, config)
            .get()
            .build()

        val rawBody = try {
            httpClient.executeRaw(request)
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
            throw JellyfinApiException(context.getString(R.string.jellyfin_lyrics_parse_failed), cause = e)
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
        val baseUrl = httpClient.requireReadyConfig(config)
        val capabilityUrl = baseUrl.newBuilder().addPathSegments("HLrcLib/Capabilities").build()
        val capabilities = httpClient.executeJson<JellyfinRubyCapabilities>(
            httpClient.authorizedRequestBuilder(capabilityUrl, baseUrl, config).get().build(),
        )
        if (!capabilities.rubySupported) return@runCatching lines
        val rubyUrl = baseUrl.newBuilder().addPathSegments("HLrcLib/Ruby").build()
        lines.chunked(500).flatMap { batch ->
            val body = gson.toJson(mapOf("lines" to batch.map { it.text }, "mode" to "hiragana"))
            val request = httpClient.authorizedRequestBuilder(rubyUrl, baseUrl, config)
                .post(body.toRequestBody(JellyfinHttpClient.JSON_MEDIA_TYPE))
                .build()
            val ruby = httpClient.executeJson<JellyfinRubyResponse>(request).lines
            require(ruby.size == batch.size) { context.getString(R.string.jellyfin_ruby_invalid_response) }
            batch.zip(ruby) { line, spans ->
                require(spans.joinToString("") { it.text } == line.text) { context.getString(R.string.jellyfin_ruby_mismatch) }
                line.copy(ruby = spans)
            }
        }
    }
}
