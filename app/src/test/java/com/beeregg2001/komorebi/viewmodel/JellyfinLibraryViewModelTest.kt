package com.beeregg2001.komorebi.viewmodel

import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinCollectionType
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinUserViewDto
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinVodItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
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
                JellyfinLibraryFilter.FILTER_MUSIC_ALL_ID,
                JellyfinLibraryFilter.FILTER_MUSIC_KARAOKE_ID,
                "v-music",
                "v-playlists",
                "v-movies",
                "v-shows",
            ),
            filters.map { it.id },
        )
        assertEquals(
            listOf("続きから", "すべて", "すべて", "カラオケ", "Music", "Playlists", "映画", "アニメ"),
            filters.map { it.label },
        )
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
            JellyfinLibraryBackAction.EXIT_TO_LAUNCHER,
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
    fun filtersForMode_splitsVideoAndMusicViewsCleanly() {
        val all = listOf(
            JellyfinLibraryFilter.Resume,
            JellyfinLibraryFilter.All,
            JellyfinLibraryFilter.View("v-movies", "映画", JellyfinCollectionType.MOVIES),
            JellyfinLibraryFilter.View("v-shows", "アニメ", JellyfinCollectionType.TV_SHOWS),
            JellyfinLibraryFilter.View("v-music", "Music", JellyfinCollectionType.MUSIC),
            JellyfinLibraryFilter.View("v-playlists", "Playlists", JellyfinCollectionType.PLAYLISTS),
        )

        assertEquals(
            listOf(
                JellyfinLibraryFilter.FILTER_RESUME_ID,
                JellyfinLibraryFilter.FILTER_ALL_ID,
                "v-movies",
                "v-shows",
            ),
            filtersForMode(all, JellyfinLibraryMode.VIDEO).map { it.id },
        )
        assertEquals(
            listOf("v-music", "v-playlists"),
            filtersForMode(all, JellyfinLibraryMode.MUSIC).map { it.id },
        )
    }

    @Test
    fun resolveModeFilterId_prefersAllMusicAndKaraokeMixesAllLibraries() {
        val all = listOf(
            JellyfinLibraryFilter.Resume,
            JellyfinLibraryFilter.All,
            JellyfinLibraryFilter.AllMusic,
            JellyfinLibraryFilter.Karaoke,
            JellyfinLibraryFilter.View("v-movies", "映画", JellyfinCollectionType.MOVIES),
            JellyfinLibraryFilter.View("v-music", "Music", JellyfinCollectionType.MUSIC),
        )

        assertEquals(
            listOf(
                JellyfinLibraryFilter.FILTER_MUSIC_ALL_ID,
                JellyfinLibraryFilter.FILTER_MUSIC_KARAOKE_ID,
                "v-music",
            ),
            filtersForMode(all, JellyfinLibraryMode.MUSIC).map { it.id },
        )
        assertEquals(
            JellyfinLibraryFilter.FILTER_MUSIC_ALL_ID,
            resolveModeFilterId(all, JellyfinLibraryMode.MUSIC, null),
        )
        assertEquals(
            JellyfinLibraryFilter.FILTER_MUSIC_KARAOKE_ID,
            resolveModeFilterId(all, JellyfinLibraryMode.MUSIC, JellyfinLibraryFilter.FILTER_MUSIC_KARAOKE_ID),
        )
        assertNull(resolveMusicParentId(JellyfinLibraryFilter.AllMusic, JellyfinMusicCategory.ALBUMS))
        assertNull(resolveMusicParentId(JellyfinLibraryFilter.Karaoke, JellyfinMusicCategory.TRACKS))
        assertEquals(listOf(JellyfinVodItem.TYPE_AUDIO), itemTypesForFilter(JellyfinLibraryFilter.Karaoke))
    }

    @Test
    fun availableModes_includesMusicOnlyWhenMusicOrPlaylistsViewExists() {
        val videoOnly = listOf(
            JellyfinLibraryFilter.Resume,
            JellyfinLibraryFilter.All,
            JellyfinLibraryFilter.View("v-movies", "映画", JellyfinCollectionType.MOVIES),
        )
        val withMusic = videoOnly + JellyfinLibraryFilter.View("v-music", "Music", JellyfinCollectionType.MUSIC)
        val withPlaylistsOnly = videoOnly + JellyfinLibraryFilter.View("v-pl", "Playlists", JellyfinCollectionType.PLAYLISTS)

        assertEquals(listOf(JellyfinLibraryMode.VIDEO), availableModes(videoOnly))
        assertEquals(listOf(JellyfinLibraryMode.VIDEO, JellyfinLibraryMode.MUSIC), availableModes(withMusic))
        assertEquals(listOf(JellyfinLibraryMode.VIDEO, JellyfinLibraryMode.MUSIC), availableModes(withPlaylistsOnly))
    }

    @Test
    fun resolveModeFilterId_honorsRememberedAndDefaultsPerMode() {
        val all = listOf(
            JellyfinLibraryFilter.Resume,
            JellyfinLibraryFilter.All,
            JellyfinLibraryFilter.View("v-movies", "映画", JellyfinCollectionType.MOVIES),
            JellyfinLibraryFilter.View("v-pl", "Playlists", JellyfinCollectionType.PLAYLISTS),
            JellyfinLibraryFilter.View("v-music", "Music", JellyfinCollectionType.MUSIC),
        )
        val playlistsOnly = all.filterNot { it.id == "v-music" }
        val videoOnly = all.filterNot { it.isMusicOrPlaylistsFilter() }

        // Remembered valid / invalid
        assertEquals("v-movies", resolveModeFilterId(all, JellyfinLibraryMode.VIDEO, remembered = "v-movies"))
        assertEquals(
            JellyfinLibraryFilter.FILTER_RESUME_ID,
            resolveModeFilterId(all, JellyfinLibraryMode.VIDEO, remembered = "v-music"),
        )
        assertEquals("v-pl", resolveModeFilterId(all, JellyfinLibraryMode.MUSIC, remembered = "v-pl"))
        assertEquals("v-music", resolveModeFilterId(all, JellyfinLibraryMode.MUSIC, remembered = "v-movies"))

        // Defaults
        assertEquals(JellyfinLibraryFilter.FILTER_RESUME_ID, resolveModeFilterId(all, JellyfinLibraryMode.VIDEO, null))
        assertEquals("v-music", resolveModeFilterId(all, JellyfinLibraryMode.MUSIC, null))
        assertEquals("v-pl", resolveModeFilterId(playlistsOnly, JellyfinLibraryMode.MUSIC, null))
        assertNull(resolveModeFilterId(videoOnly, JellyfinLibraryMode.MUSIC, null))
    }

    @Test
    fun jellyfinLibraryEntryForItem_mapsItemTypesAndModes() {
        val series = JellyfinVodItem(id = "s1", name = "Series", type = JellyfinVodItem.TYPE_SERIES)
        val album = JellyfinVodItem(id = "a1", name = "Album", type = JellyfinVodItem.TYPE_MUSIC_ALBUM)
        val artist = JellyfinVodItem(id = "ar1", name = "Artist", type = JellyfinVodItem.TYPE_MUSIC_ARTIST)
        val playlist = JellyfinVodItem(id = "p1", name = "Playlist", type = JellyfinVodItem.TYPE_PLAYLIST)
        val movie = JellyfinVodItem(id = "m1", name = "Movie", type = JellyfinVodItem.TYPE_MOVIE)

        val seriesEntry = JellyfinLibraryEntry.forItem(series)
        assertEquals(JellyfinLibraryEntry.Series(series), seriesEntry)
        assertEquals(JellyfinLibraryMode.VIDEO, seriesEntry?.mode)

        val albumEntry = JellyfinLibraryEntry.forItem(album)
        assertEquals(JellyfinLibraryEntry.Album(album), albumEntry)
        assertEquals(JellyfinLibraryMode.MUSIC, albumEntry?.mode)

        val artistEntry = JellyfinLibraryEntry.forItem(artist)
        assertEquals(JellyfinLibraryEntry.Artist(artist), artistEntry)
        assertEquals(JellyfinLibraryMode.MUSIC, artistEntry?.mode)

        val playlistEntry = JellyfinLibraryEntry.forItem(playlist)
        assertEquals(JellyfinLibraryEntry.Playlist(playlist), playlistEntry)
        assertEquals(JellyfinLibraryMode.MUSIC, playlistEntry?.mode)

        assertNull(JellyfinLibraryEntry.forItem(movie))
    }

    @Test
    fun shouldReturnToDeepLinkOrigin_respectsTopMostDetailPrecedence() {
        val series = JellyfinVodItem(id = "s1", name = "Series", type = JellyfinVodItem.TYPE_SERIES)
        val artist = JellyfinVodItem(id = "ar1", name = "Artist", type = JellyfinVodItem.TYPE_MUSIC_ARTIST)

        // Direct series deep link
        assertTrue(
            shouldReturnToDeepLinkOrigin(
                entry = JellyfinLibraryEntry.Series(series),
                selectedSeriesId = "s1",
                selectedAlbumId = null,
                selectedArtistId = null,
                selectedPlaylistId = null,
            ),
        )
        // Album opened from artist deep link -> album sits above artist, must return false
        assertFalse(
            shouldReturnToDeepLinkOrigin(
                entry = JellyfinLibraryEntry.Artist(artist),
                selectedSeriesId = null,
                selectedAlbumId = "alb-inside-artist",
                selectedArtistId = "ar1",
                selectedPlaylistId = null,
            ),
        )
        // Root entry -> false
        assertFalse(
            shouldReturnToDeepLinkOrigin(
                entry = JellyfinLibraryEntry.Root(JellyfinLibraryMode.VIDEO),
                selectedSeriesId = "s1",
                selectedAlbumId = null,
                selectedArtistId = null,
                selectedPlaylistId = null,
            ),
        )
        // Null entry -> false
        assertFalse(
            shouldReturnToDeepLinkOrigin(
                entry = null,
                selectedSeriesId = "s1",
                selectedAlbumId = null,
                selectedArtistId = null,
                selectedPlaylistId = null,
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
