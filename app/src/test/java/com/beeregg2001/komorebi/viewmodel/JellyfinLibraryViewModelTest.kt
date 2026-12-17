package com.beeregg2001.komorebi.viewmodel

import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinCollectionType
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinUserViewDto
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinVodItem
import org.junit.Assert.assertEquals
import org.junit.Test

class JellyfinLibraryViewModelTest {

    @Test
    fun buildJellyfinLibraryFilters_includesResumeAllAndVideoViewsOnly() {
        val views = listOf(
            JellyfinUserViewDto(id = "v-live", name = "Live TV", collectionType = JellyfinCollectionType.LIVE_TV),
            JellyfinUserViewDto(id = "v-music", name = "Music", collectionType = JellyfinCollectionType.MUSIC),
            JellyfinUserViewDto(id = "v-books", name = "Books", collectionType = JellyfinCollectionType.BOOKS),
            JellyfinUserViewDto(id = "v-movies", name = "映画", collectionType = JellyfinCollectionType.MOVIES),
            JellyfinUserViewDto(id = "v-shows", name = "アニメ", collectionType = JellyfinCollectionType.TV_SHOWS),
        )

        val filters = buildJellyfinLibraryFilters(views)

        assertEquals(
            listOf(
                JellyfinLibraryFilter.FILTER_RESUME_ID,
                JellyfinLibraryFilter.FILTER_ALL_ID,
                "v-movies",
                "v-shows",
            ),
            filters.map { it.id },
        )
        assertEquals(listOf("続きから", "すべて", "映画", "アニメ"), filters.map { it.label })
    }

    @Test
    fun itemTypesForFilter_mapsCollectionTypes() {
        assertEquals(
            listOf(JellyfinVodItem.TYPE_MOVIE),
            itemTypesForFilter(JellyfinLibraryFilter.View("1", "映画", JellyfinCollectionType.MOVIES)),
        )
        assertEquals(
            listOf(JellyfinVodItem.TYPE_SERIES),
            itemTypesForFilter(JellyfinLibraryFilter.View("2", "アニメ", JellyfinCollectionType.TV_SHOWS)),
        )
    }

    @Test
    fun resolveJellyfinLibraryBackAction_enforcesExactPriorityOrder() {
        assertEquals(
            JellyfinLibraryBackAction.CLOSE_SORT_MENU,
            resolveJellyfinLibraryBackAction(
                isSortMenuOpen = true,
                isSearchBarVisible = true,
                activeSearchQuery = "abc",
                hasSelectedSeries = true,
            ),
        )
        assertEquals(
            JellyfinLibraryBackAction.HIDE_SEARCH_BAR,
            resolveJellyfinLibraryBackAction(
                isSortMenuOpen = false,
                isSearchBarVisible = true,
                activeSearchQuery = "abc",
                hasSelectedSeries = true,
            ),
        )
        assertEquals(
            JellyfinLibraryBackAction.CLEAR_SEARCH,
            resolveJellyfinLibraryBackAction(
                isSortMenuOpen = false,
                isSearchBarVisible = false,
                activeSearchQuery = "abc",
                hasSelectedSeries = true,
            ),
        )
        assertEquals(
            JellyfinLibraryBackAction.EXIT_SERIES_DETAIL,
            resolveJellyfinLibraryBackAction(
                isSortMenuOpen = false,
                isSearchBarVisible = false,
                activeSearchQuery = "",
                hasSelectedSeries = true,
            ),
        )
        assertEquals(
            JellyfinLibraryBackAction.CLOSE_LIBRARY,
            resolveJellyfinLibraryBackAction(
                isSortMenuOpen = false,
                isSearchBarVisible = false,
                activeSearchQuery = "",
                hasSelectedSeries = false,
            ),
        )
    }
}
