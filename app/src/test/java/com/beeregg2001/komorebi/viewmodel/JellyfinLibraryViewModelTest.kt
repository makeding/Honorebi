package com.beeregg2001.komorebi.viewmodel

import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinCollectionType
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinUserViewDto
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinVodItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class JellyfinLibraryViewModelTest {

    @Test
    fun buildJellyfinLibraryFilters_includesResumeAllVideoMusicAndPlaylistsAndSkipsLiveTvAndBooks() {
        val views = listOf(
            JellyfinUserViewDto(id = "v-live", name = "Live TV", collectionType = JellyfinCollectionType.LIVE_TV),
            JellyfinUserViewDto(id = "v-music", name = "Music", collectionType = JellyfinCollectionType.MUSIC),
            JellyfinUserViewDto(id = "v-playlists", name = "Playlists", collectionType = JellyfinCollectionType.PLAYLISTS),
            JellyfinUserViewDto(id = "v-books", name = "Books", collectionType = JellyfinCollectionType.BOOKS),
            JellyfinUserViewDto(id = "v-movies", name = "映画", collectionType = JellyfinCollectionType.MOVIES),
            JellyfinUserViewDto(id = "v-shows", name = "アニメ", collectionType = JellyfinCollectionType.TV_SHOWS),
        )

        val filters = buildJellyfinLibraryFilters(views)

        assertEquals(
            listOf(
                JellyfinLibraryFilter.FILTER_RESUME_ID,
                JellyfinLibraryFilter.FILTER_ALL_ID,
                "v-music",
                "v-playlists",
                "v-movies",
                "v-shows",
            ),
            filters.map { it.id },
        )
        assertEquals(listOf("続きから", "すべて", "Music", "Playlists", "映画", "アニメ"), filters.map { it.label })
    }

    @Test
    fun itemTypesForFilter_mapsCollectionTypesIncludingMusicAndPlaylists() {
        assertEquals(
            listOf(JellyfinVodItem.TYPE_MOVIE),
            itemTypesForFilter(JellyfinLibraryFilter.View("1", "映画", JellyfinCollectionType.MOVIES)),
        )
        assertEquals(
            listOf(JellyfinVodItem.TYPE_SERIES),
            itemTypesForFilter(JellyfinLibraryFilter.View("2", "アニメ", JellyfinCollectionType.TV_SHOWS)),
        )
        assertEquals(
            listOf(JellyfinVodItem.TYPE_MUSIC_ALBUM),
            itemTypesForFilter(JellyfinLibraryFilter.View("3", "音楽", JellyfinCollectionType.MUSIC)),
        )
        assertEquals(
            listOf(JellyfinVodItem.TYPE_PLAYLIST),
            itemTypesForFilter(JellyfinLibraryFilter.View("4", "プレイリスト", JellyfinCollectionType.PLAYLISTS)),
        )
    }

    @Test
    fun isMusicOrPlaylistsFilter_matchesMusicPlaylistsCollectionTypeAndPlaylistsLabel() {
        assertTrue(JellyfinLibraryFilter.View("m1", "Music", JellyfinCollectionType.MUSIC).isMusicOrPlaylistsFilter())
        assertTrue(JellyfinLibraryFilter.View("p1", "プレイリスト", JellyfinCollectionType.PLAYLISTS).isMusicOrPlaylistsFilter())
        assertTrue(JellyfinLibraryFilter.View("p2", "Playlists", null).isMusicOrPlaylistsFilter())
        assertFalse(JellyfinLibraryFilter.View("v1", "映画", JellyfinCollectionType.MOVIES).isMusicOrPlaylistsFilter())
        assertFalse(JellyfinLibraryFilter.All.isMusicOrPlaylistsFilter())
    }

    @Test
    fun resolveMusicParentId_routesParentCorrectlyAcrossMusicAndPlaylistsViews() {
        val musicView = JellyfinLibraryFilter.View("m1", "Music", JellyfinCollectionType.MUSIC)
        val playlistsView = JellyfinLibraryFilter.View("p1", "Playlists", JellyfinCollectionType.PLAYLISTS)
        val labelPlaylistsView = JellyfinLibraryFilter.View("p2", "Playlists", null)

        assertEquals("m1", resolveMusicParentId(musicView, JellyfinMusicCategory.ALBUMS))
        assertEquals("m1", resolveMusicParentId(musicView, JellyfinMusicCategory.ARTISTS))
        assertEquals("m1", resolveMusicParentId(musicView, JellyfinMusicCategory.TRACKS))
        assertEquals("m1", resolveMusicParentId(musicView, null))
        assertEquals(null, resolveMusicParentId(musicView, JellyfinMusicCategory.PLAYLISTS))

        assertEquals("p1", resolveMusicParentId(playlistsView, JellyfinMusicCategory.PLAYLISTS))
        assertEquals(null, resolveMusicParentId(playlistsView, JellyfinMusicCategory.ALBUMS))
        assertEquals(null, resolveMusicParentId(playlistsView, JellyfinMusicCategory.ARTISTS))
        assertEquals(null, resolveMusicParentId(playlistsView, JellyfinMusicCategory.TRACKS))
        assertEquals(null, resolveMusicParentId(playlistsView, null))

        assertEquals("p2", resolveMusicParentId(labelPlaylistsView, JellyfinMusicCategory.PLAYLISTS))
        assertEquals(null, resolveMusicParentId(labelPlaylistsView, JellyfinMusicCategory.ALBUMS))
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
                hasSelectedAlbum = true,
                hasSelectedArtist = true,
                hasSelectedPlaylist = true,
                hasActiveMusicCategory = true,
            ),
        )
        assertEquals(
            JellyfinLibraryBackAction.HIDE_SEARCH_BAR,
            resolveJellyfinLibraryBackAction(
                isSortMenuOpen = false,
                isSearchBarVisible = true,
                activeSearchQuery = "abc",
                hasSelectedSeries = true,
                hasSelectedAlbum = true,
                hasSelectedArtist = true,
                hasSelectedPlaylist = true,
                hasActiveMusicCategory = true,
            ),
        )
        assertEquals(
            JellyfinLibraryBackAction.CLEAR_SEARCH,
            resolveJellyfinLibraryBackAction(
                isSortMenuOpen = false,
                isSearchBarVisible = false,
                activeSearchQuery = "abc",
                hasSelectedSeries = true,
                hasSelectedAlbum = true,
                hasSelectedArtist = true,
                hasSelectedPlaylist = true,
                hasActiveMusicCategory = true,
            ),
        )
        assertEquals(
            JellyfinLibraryBackAction.EXIT_ALBUM_DETAIL,
            resolveJellyfinLibraryBackAction(
                isSortMenuOpen = false,
                isSearchBarVisible = false,
                activeSearchQuery = "",
                hasSelectedSeries = true,
                hasSelectedAlbum = true,
                hasSelectedArtist = true,
                hasSelectedPlaylist = true,
                hasActiveMusicCategory = true,
            ),
        )
        assertEquals(
            JellyfinLibraryBackAction.EXIT_ARTIST_DETAIL,
            resolveJellyfinLibraryBackAction(
                isSortMenuOpen = false,
                isSearchBarVisible = false,
                activeSearchQuery = "",
                hasSelectedSeries = true,
                hasSelectedAlbum = false,
                hasSelectedArtist = true,
                hasSelectedPlaylist = true,
                hasActiveMusicCategory = true,
            ),
        )
        assertEquals(
            JellyfinLibraryBackAction.EXIT_PLAYLIST_DETAIL,
            resolveJellyfinLibraryBackAction(
                isSortMenuOpen = false,
                isSearchBarVisible = false,
                activeSearchQuery = "",
                hasSelectedSeries = true,
                hasSelectedAlbum = false,
                hasSelectedArtist = false,
                hasSelectedPlaylist = true,
                hasActiveMusicCategory = true,
            ),
        )
        assertEquals(
            JellyfinLibraryBackAction.EXIT_MUSIC_CATEGORY,
            resolveJellyfinLibraryBackAction(
                isSortMenuOpen = false,
                isSearchBarVisible = false,
                activeSearchQuery = "",
                hasSelectedSeries = true,
                hasSelectedAlbum = false,
                hasSelectedArtist = false,
                hasSelectedPlaylist = false,
                hasActiveMusicCategory = true,
            ),
        )
        assertEquals(
            JellyfinLibraryBackAction.EXIT_SERIES_DETAIL,
            resolveJellyfinLibraryBackAction(
                isSortMenuOpen = false,
                isSearchBarVisible = false,
                activeSearchQuery = "",
                hasSelectedSeries = true,
                hasActiveMusicCategory = false,
            ),
        )
        assertEquals(
            JellyfinLibraryBackAction.CLOSE_LIBRARY,
            resolveJellyfinLibraryBackAction(
                isSortMenuOpen = false,
                isSearchBarVisible = false,
                activeSearchQuery = "",
                hasSelectedSeries = false,
                hasActiveMusicCategory = false,
            ),
        )
    }

    @Test
    fun singleTrackAlbumHelpers_bypassDetailScreenOnlyWhenSingleTrack() {
        val oneTrackAlbum = JellyfinVodItem(
            id = "alb-1",
            name = "Single",
            type = JellyfinVodItem.TYPE_MUSIC_ALBUM,
            childCount = 1,
        )
        val unknownCountAlbum = oneTrackAlbum.copy(id = "alb-unknown", childCount = null)
        val multiTrackAlbum = oneTrackAlbum.copy(id = "alb-multi", childCount = 8)
        val singleTrackList = listOf(
            JellyfinVodItem(id = "trk-1", name = "Song 1", type = JellyfinVodItem.TYPE_AUDIO),
        )
        val multiTrackList = singleTrackList + JellyfinVodItem(
            id = "trk-2",
            name = "Song 2",
            type = JellyfinVodItem.TYPE_AUDIO,
        )

        assertTrue(shouldDeferAlbumSelection(oneTrackAlbum, allowDirectSingleTrack = true))
        assertTrue(shouldDeferAlbumSelection(unknownCountAlbum, allowDirectSingleTrack = true))
        assertFalse(shouldDeferAlbumSelection(multiTrackAlbum, allowDirectSingleTrack = true))
        assertFalse(shouldDeferAlbumSelection(oneTrackAlbum, allowDirectSingleTrack = false))

        assertTrue(shouldDirectPlayAlbumTracks(singleTrackList, allowDirectSingleTrack = true))
        assertFalse(shouldDirectPlayAlbumTracks(multiTrackList, allowDirectSingleTrack = true))
        assertFalse(shouldDirectPlayAlbumTracks(emptyList(), allowDirectSingleTrack = true))
        assertFalse(shouldDirectPlayAlbumTracks(singleTrackList, allowDirectSingleTrack = false))
    }
}
