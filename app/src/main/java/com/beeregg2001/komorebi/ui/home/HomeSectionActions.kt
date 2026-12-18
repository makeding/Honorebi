package com.beeregg2001.komorebi.ui.home

import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinVodItem
import com.beeregg2001.komorebi.data.model.Channel
import com.beeregg2001.komorebi.util.TitleNormalizer
import com.beeregg2001.komorebi.viewmodel.SeriesInfo

/** Target destination when jumping from a Home card to a recorded series or related recordings. */
sealed interface SeriesJumpTarget {
    val displayTitle: String

    data class BySeriesId(
        val seriesId: Int,
        override val displayTitle: String,
    ) : SeriesJumpTarget

    data class ByKeyword(
        val query: String,
        override val displayTitle: String,
    ) : SeriesJumpTarget
}

/**
 * Resolves the best recorded-series or keyword-search jump target for a program title.
 * Prefers an explicit [explicitSeriesId], then a matching [SeriesInfo] from [groupedSeries],
 * and finally falls back to a normalized title keyword search.
 */
fun resolveSeriesJumpTarget(
    rawTitle: String?,
    explicitSeriesId: Int? = null,
    explicitSeriesName: String? = null,
    groupedSeries: Map<String, List<SeriesInfo>> = emptyMap(),
): SeriesJumpTarget? {
    val allSeries = groupedSeries.values.flatten()
    val extractedTitle = TitleNormalizer.extractDisplayTitle(rawTitle)
        .takeIf { it.isNotBlank() && it != "不明な番組" }

    if (explicitSeriesId != null) {
        val matched = allSeries.firstOrNull { it.seriesId == explicitSeriesId }
        val displayTitle = explicitSeriesName?.takeIf { it.isNotBlank() }
            ?: matched?.displayTitle?.takeIf { it.isNotBlank() }
            ?: extractedTitle
            ?: "シリーズ"
        return SeriesJumpTarget.BySeriesId(
            seriesId = explicitSeriesId,
            displayTitle = displayTitle,
        )
    }

    val searchSeed = explicitSeriesName?.takeIf { it.isNotBlank() } ?: extractedTitle ?: return null
    val normalizedSeed = TitleNormalizer.extractDisplayTitle(searchSeed)
        .takeIf { it.isNotBlank() && it != "不明な番組" }
        ?: searchSeed

    val matchedSeries = allSeries.firstOrNull { series ->
        series.seriesId != null && (
            series.displayTitle.equals(searchSeed, ignoreCase = true) ||
                series.displayTitle.equals(normalizedSeed, ignoreCase = true) ||
                TitleNormalizer.extractDisplayTitle(series.displayTitle).equals(normalizedSeed, ignoreCase = true)
            )
    }
    if (matchedSeries?.seriesId != null) {
        return SeriesJumpTarget.BySeriesId(
            seriesId = matchedSeries.seriesId,
            displayTitle = matchedSeries.displayTitle,
        )
    }

    val sqlQuery = TitleNormalizer.toSqlSearchQuery(normalizedSeed).trim()
    if (sqlQuery.isBlank()) return null
    return SeriesJumpTarget.ByKeyword(
        query = sqlQuery,
        displayTitle = normalizedSeed,
    )
}

/**
 * Resolves the target Jellyfin series [JellyfinVodItem] for drilling down into seasons/episodes.
 * Returns null for standalone movies/videos without a parent [JellyfinVodItem.seriesId].
 */
fun resolveJellyfinSeriesTarget(item: JellyfinVodItem): JellyfinVodItem? {
    if (item.isSeries) return item
    val seriesId = item.seriesId?.takeIf { it.isNotBlank() } ?: return null
    return JellyfinVodItem(
        id = seriesId,
        name = item.seriesName?.takeIf { it.isNotBlank() } ?: item.name,
        type = JellyfinVodItem.TYPE_SERIES,
        overview = item.overview,
        productionYear = item.productionYear,
    )
}

/** Finds a live [Channel] matching [channelId] across all broadcast groups. */
fun resolveMatchingChannel(
    channelId: String?,
    groupedChannels: Map<String, List<Channel>>,
): Channel? {
    if (channelId.isNullOrBlank()) return null
    return groupedChannels.values.flatten().firstOrNull { it.id == channelId }
}
