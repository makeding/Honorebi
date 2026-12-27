package com.beeregg2001.komorebi.data.repository.jellyfin

import android.content.Context
import com.beeregg2001.komorebi.R
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinApiException
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinCollectionType
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinItemsResponse
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinServerConfig
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinUserDataDto
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinUserViewDto
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinUserViewsResponse
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinVodItem
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinVodItemDto
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinVodPage
import com.google.gson.Gson
import okhttp3.RequestBody.Companion.toRequestBody

internal class JellyfinVodService(
    private val context: Context,
    private val httpClient: JellyfinHttpClient,
    private val mapper: JellyfinDtoMapper,
    private val gson: Gson,
) {
    suspend fun getUserViews(
        config: JellyfinServerConfig,
        includeSkippedInPhase1: Boolean = false,
    ): Result<List<JellyfinUserViewDto>> = runJellyfinRequest {
        val baseUrl = httpClient.requireReadyConfig(config)
        val url = baseUrl.newBuilder()
            .addPathSegments("Users/${config.userId}/Views")
            .build()

        val request = httpClient.authorizedRequestBuilder(url, baseUrl, config)
            .get()
            .build()

        val response = httpClient.executeJson<JellyfinUserViewsResponse>(request)
        val views = response.items.orEmpty()
        if (includeSkippedInPhase1) {
            views
        } else {
            views.filter { JellyfinCollectionType.isSupportedInPhase1(it.collectionType) }
        }
    }

    suspend fun getRemoteItem(config: JellyfinServerConfig, itemId: String): Result<JellyfinVodItem> = runJellyfinRequest {
        val baseUrl = httpClient.requireReadyConfig(config)
        val url = baseUrl.newBuilder()
            .addPathSegments("Users/${config.userId}/Items")
            .addPathSegment(itemId)
            .addQueryParameter("Fields", JellyfinDtoMapper.VOD_ITEM_FIELDS)
            .build()
        val item = httpClient.executeJson<JellyfinVodItemDto>(httpClient.authorizedRequestBuilder(url, baseUrl, config).get().build())
        requireNotNull(mapper.mapVodItem(item)) { context.getString(R.string.jellyfin_item_fetch_failed) }
    }

    suspend fun getRemoteItems(config: JellyfinServerConfig, itemIds: List<String>): Result<List<JellyfinVodItem>> = runJellyfinRequest {
        val baseUrl = httpClient.requireReadyConfig(config)
        val uniqueIds = itemIds.distinct()
        val items = uniqueIds.chunked(200).flatMap { ids ->
            val url = baseUrl.newBuilder()
                .addPathSegments("Users/${config.userId}/Items")
                .addQueryParameter("Ids", ids.joinToString(","))
                .addQueryParameter("Fields", JellyfinDtoMapper.VOD_ITEM_FIELDS)
                .addQueryParameter("Recursive", "true")
                .addQueryParameter("Limit", ids.size.toString())
                .build()
            val response = httpClient.executeJson<JellyfinItemsResponse>(httpClient.authorizedRequestBuilder(url, baseUrl, config).get().build())
            response.items.orEmpty().mapNotNull(mapper::mapVodItem)
        }.associateBy { it.id }
        itemIds.map { requireNotNull(items[it]) { context.getString(R.string.jellyfin_item_fetch_failed) } }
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

    internal suspend fun queryUserItems(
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
        val baseUrl = httpClient.requireReadyConfig(config)
        val urlBuilder = baseUrl.newBuilder()
            .addPathSegments("Users/${config.userId}/Items")
            .addQueryParameter("Fields", JellyfinDtoMapper.VOD_ITEM_FIELDS)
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

        val request = httpClient.authorizedRequestBuilder(urlBuilder.build(), baseUrl, config)
            .get()
            .build()

        val response = httpClient.executeJson<JellyfinItemsResponse>(request)
        val mapped = response.items.orEmpty().mapNotNull(mapper::mapVodItem)
        return JellyfinVodPage(
            items = mapped,
            totalRecordCount = response.totalRecordCount ?: mapped.size,
        )
    }

    suspend fun getResumeItems(
        config: JellyfinServerConfig,
        limit: Int = 30,
    ): Result<List<JellyfinVodItem>> = runJellyfinRequest {
        val baseUrl = httpClient.requireReadyConfig(config)
        val url = baseUrl.newBuilder()
            .addPathSegments("Users/${config.userId}/Items/Resume")
            .addQueryParameter("MediaTypes", "Video")
            .addQueryParameter("Fields", JellyfinDtoMapper.VOD_ITEM_FIELDS)
            .addQueryParameter("EnableImages", "true")
            .addQueryParameter("EnableUserData", "true")
            .addQueryParameter("Limit", limit.coerceAtLeast(1).toString())
            .build()

        val request = httpClient.authorizedRequestBuilder(url, baseUrl, config)
            .get()
            .build()

        val response = httpClient.executeJson<JellyfinItemsResponse>(request)
        response.items.orEmpty().mapNotNull(mapper::mapVodItem)
    }

    suspend fun getLatestItems(
        config: JellyfinServerConfig,
        parentId: String? = null,
        limit: Int = 30,
    ): Result<List<JellyfinVodItem>> = runCatching {
        val baseUrl = httpClient.requireReadyConfig(config)
        val urlBuilder = baseUrl.newBuilder()
            .addPathSegments("Users/${config.userId}/Items/Latest")
            .addQueryParameter("Fields", JellyfinDtoMapper.VOD_ITEM_FIELDS)
            .addQueryParameter("EnableImages", "true")
            .addQueryParameter("EnableUserData", "true")
            .addQueryParameter("Limit", limit.coerceAtLeast(1).toString())

        if (!parentId.isNullOrBlank()) {
            urlBuilder.addQueryParameter("ParentId", parentId.trim())
        }

        val request = httpClient.authorizedRequestBuilder(urlBuilder.build(), baseUrl, config)
            .get()
            .build()

        val items = httpClient.executeJson<Array<JellyfinVodItemDto>>(request)
        items.mapNotNull(mapper::mapVodItem)
    }

    suspend fun getSeasons(
        config: JellyfinServerConfig,
        seriesId: String,
    ): Result<List<JellyfinVodItem>> = runCatching {
        val baseUrl = httpClient.requireReadyConfig(config)
        val cleanSeriesId = seriesId.trim()
        if (cleanSeriesId.isEmpty()) {
            throw JellyfinApiException(context.getString(R.string.jellyfin_invalid_series_id))
        }
        val url = baseUrl.newBuilder()
            .addPathSegments("Shows/$cleanSeriesId/Seasons")
            .addQueryParameter("UserId", config.userId)
            .addQueryParameter("Fields", JellyfinDtoMapper.VOD_ITEM_FIELDS)
            .addQueryParameter("EnableImages", "true")
            .addQueryParameter("EnableUserData", "true")
            .build()

        val request = httpClient.authorizedRequestBuilder(url, baseUrl, config)
            .get()
            .build()

        val response = httpClient.executeJson<JellyfinItemsResponse>(request)
        response.items.orEmpty().mapNotNull(mapper::mapVodItem)
    }

    suspend fun getEpisodes(
        config: JellyfinServerConfig,
        seriesId: String,
        seasonId: String? = null,
    ): Result<List<JellyfinVodItem>> = runCatching {
        val baseUrl = httpClient.requireReadyConfig(config)
        val cleanSeriesId = seriesId.trim()
        if (cleanSeriesId.isEmpty()) {
            throw JellyfinApiException(context.getString(R.string.jellyfin_invalid_series_id))
        }
        val urlBuilder = baseUrl.newBuilder()
            .addPathSegments("Shows/$cleanSeriesId/Episodes")
            .addQueryParameter("UserId", config.userId)
            .addQueryParameter("Fields", JellyfinDtoMapper.VOD_ITEM_FIELDS)
            .addQueryParameter("EnableImages", "true")
            .addQueryParameter("EnableUserData", "true")

        if (!seasonId.isNullOrBlank()) {
            urlBuilder.addQueryParameter("SeasonId", seasonId.trim())
        }

        val request = httpClient.authorizedRequestBuilder(urlBuilder.build(), baseUrl, config)
            .get()
            .build()

        val response = httpClient.executeJson<JellyfinItemsResponse>(request)
        response.items.orEmpty().mapNotNull(mapper::mapVodItem)
    }

    suspend fun setItemFavorite(
        config: JellyfinServerConfig,
        itemId: String,
        isFavorite: Boolean,
    ): Result<Boolean> = runCatching {
        val baseUrl = httpClient.requireReadyConfig(config)
        val cleanItemId = itemId.trim()
        if (cleanItemId.isEmpty()) {
            throw JellyfinApiException(context.getString(R.string.jellyfin_invalid_item_id))
        }
        val url = baseUrl.newBuilder()
            .addPathSegments("Users/${config.userId}/FavoriteItems/$cleanItemId")
            .build()

        val builder = httpClient.authorizedRequestBuilder(url, baseUrl, config)
        val request = if (isFavorite) {
            builder.post("".toRequestBody(null)).build()
        } else {
            builder.delete().build()
        }

        val rawBody = httpClient.executeRaw(request)
        if (rawBody.isBlank()) {
            isFavorite
        } else {
            runCatching { gson.fromJson(rawBody, JellyfinUserDataDto::class.java)?.isFavorite }.getOrNull()
                ?: isFavorite
        }
    }
}
