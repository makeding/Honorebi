package com.beeregg2001.komorebi.viewmodel

import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinCollectionType
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinVodItem

enum class JellyfinLibraryMode(val label: String) {
    VIDEO("映像"),
    MUSIC("音楽"),
}

sealed interface JellyfinLibraryEntry {
    val mode: JellyfinLibraryMode

    data class Root(override val mode: JellyfinLibraryMode) : JellyfinLibraryEntry

    data class Series(val item: JellyfinVodItem) : JellyfinLibraryEntry {
        override val mode: JellyfinLibraryMode = JellyfinLibraryMode.VIDEO
    }

    data class Album(val item: JellyfinVodItem) : JellyfinLibraryEntry {
        override val mode: JellyfinLibraryMode = JellyfinLibraryMode.MUSIC
    }

    data class Artist(val item: JellyfinVodItem) : JellyfinLibraryEntry {
        override val mode: JellyfinLibraryMode = JellyfinLibraryMode.MUSIC
    }

    data class Playlist(val item: JellyfinVodItem) : JellyfinLibraryEntry {
        override val mode: JellyfinLibraryMode = JellyfinLibraryMode.MUSIC
    }

    companion object {
        fun forItem(item: JellyfinVodItem): JellyfinLibraryEntry? = when {
            item.isSeries -> Series(item)
            item.isMusicAlbum -> Album(item)
            item.isMusicArtist -> Artist(item)
            item.isPlaylist -> Playlist(item)
            else -> null
        }
    }
}

internal fun JellyfinLibraryFilter.mode(): JellyfinLibraryMode =
    if (isMusicOrPlaylistsFilter()) JellyfinLibraryMode.MUSIC else JellyfinLibraryMode.VIDEO

internal fun filtersForMode(
    all: List<JellyfinLibraryFilter>,
    mode: JellyfinLibraryMode,
): List<JellyfinLibraryFilter> = when (mode) {
    JellyfinLibraryMode.VIDEO -> all.filter { !it.isMusicOrPlaylistsFilter() }
    JellyfinLibraryMode.MUSIC -> all.filter { it.isMusicOrPlaylistsFilter() }
}

internal fun availableModes(
    all: List<JellyfinLibraryFilter>,
): List<JellyfinLibraryMode> = buildList {
    add(JellyfinLibraryMode.VIDEO)
    if (all.any { it.isMusicOrPlaylistsFilter() }) {
        add(JellyfinLibraryMode.MUSIC)
    }
}

internal fun resolveModeFilterId(
    all: List<JellyfinLibraryFilter>,
    mode: JellyfinLibraryMode,
    remembered: String?,
): String? {
    val modeFilters = filtersForMode(all, mode)
    if (remembered != null && modeFilters.any { it.id == remembered }) {
        return remembered
    }
    return when (mode) {
        JellyfinLibraryMode.VIDEO -> modeFilters
            .firstOrNull { it.id == JellyfinLibraryFilter.FILTER_RESUME_ID }
            ?.id
            ?: modeFilters.firstOrNull { it.id == JellyfinLibraryFilter.FILTER_ALL_ID }?.id
            ?: modeFilters.firstOrNull()?.id
        JellyfinLibraryMode.MUSIC -> modeFilters
            .firstOrNull { it.id == JellyfinLibraryFilter.FILTER_MUSIC_ALL_ID }
            ?.id
            ?: modeFilters
                .firstOrNull {
                    it is JellyfinLibraryFilter.View &&
                        it.collectionType.equals(JellyfinCollectionType.MUSIC, ignoreCase = true)
                }
                ?.id
            ?: modeFilters
                .firstOrNull {
                    it is JellyfinLibraryFilter.View && (
                        it.collectionType.equals(JellyfinCollectionType.PLAYLISTS, ignoreCase = true) ||
                            it.label.equals("Playlists", ignoreCase = true)
                        )
                }
                ?.id
    }
}

internal fun shouldReturnToDeepLinkOrigin(
    entry: JellyfinLibraryEntry?,
    selectedSeriesId: String?,
    selectedAlbumId: String?,
    selectedArtistId: String?,
    selectedPlaylistId: String?,
): Boolean {
    if (entry == null || entry is JellyfinLibraryEntry.Root) return false
    return when {
        selectedAlbumId != null -> entry is JellyfinLibraryEntry.Album && entry.item.id == selectedAlbumId
        selectedArtistId != null -> entry is JellyfinLibraryEntry.Artist && entry.item.id == selectedArtistId
        selectedPlaylistId != null -> entry is JellyfinLibraryEntry.Playlist && entry.item.id == selectedPlaylistId
        selectedSeriesId != null -> entry is JellyfinLibraryEntry.Series && entry.item.id == selectedSeriesId
        else -> false
    }
}
