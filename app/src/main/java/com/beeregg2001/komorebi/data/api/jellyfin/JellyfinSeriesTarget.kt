package com.beeregg2001.komorebi.data.api.jellyfin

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
