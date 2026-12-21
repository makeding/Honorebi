package com.beeregg2001.komorebi.data.repository.jellyfin

import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinApiException
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinCollectionType
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinPlaybackMethod
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinServerConfig
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinVodItem
import com.beeregg2001.komorebi.data.api.jellyfin.androidTvAudioDeviceProfile
import com.google.gson.Gson
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@org.junit.runner.RunWith(org.robolectric.RobolectricTestRunner::class)
@org.robolectric.annotation.Config(application = android.app.Application::class, sdk = [28])
class JellyfinClientRepositoryMusicTest {

    private lateinit var server: MockWebServer
    private lateinit var repository: JellyfinClientRepository
    private lateinit var config: JellyfinServerConfig

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        repository = JellyfinClientRepository(
            context = androidx.test.core.app.ApplicationProvider.getApplicationContext(),
            okHttpClient = OkHttpClient(),
            gson = Gson(),
        )
        config = JellyfinServerConfig(
            url = server.url("/").toString().trimEnd('/'),
            userId = "user-music-1",
            accessToken = "token-music-abc",
            deviceId = "device-tv-1",
            enabled = true,
        )
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun collectionType_unlocksMusicAndPlaylistsWhileKeepingBooksSkipped() {
        assertTrue(JellyfinCollectionType.isSupportedInPhase1(JellyfinCollectionType.MUSIC))
        assertTrue(JellyfinCollectionType.isSupportedInPhase1("MUSIC"))
        assertTrue(JellyfinCollectionType.isSupportedInPhase1(JellyfinCollectionType.PLAYLISTS))
        assertFalse(JellyfinCollectionType.isSupportedInPhase1(JellyfinCollectionType.BOOKS))
        assertFalse(JellyfinCollectionType.isSupportedInPhase1("BOOKS"))
    }

    @Test
    fun androidTvAudioDeviceProfile_includesExpectedDirectPlayContainersAndTranscodeFallbacks() {
        val profile = androidTvAudioDeviceProfile()
        val directContainers = profile.directPlayProfiles
            .filter { it.type == "Audio" }
            .flatMap { it.container.orEmpty().split(",") }
            .map { it.trim().lowercase() }
            .toSet()

        val expectedFormats = listOf(
            "flac", "alac", "mp3", "aac", "m4a", "ogg", "opus", "wav", "wma", "dsf", "dff",
        )
        expectedFormats.forEach { format ->
            assertTrue("Missing DirectPlay container: $format", format in directContainers)
        }

        assertTrue(profile.transcodingProfiles.any { it.type == "Audio" && it.protocol == "hls" && it.audioCodec == "aac" })
        assertTrue(profile.transcodingProfiles.any { it.type == "Audio" && it.audioCodec == "mp3" })
        assertTrue(profile.transcodingProfiles.any { it.type == "Audio" && it.audioCodec == "aac" })
    }

    @Test
    fun getMusicAlbums_queriesExpectedParamsAndMapsAlbumMetadata() = runBlocking {
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody(
                    """
                    {
                      "TotalRecordCount": 1,
                      "Items": [
                        {
                          "Id": "alb-1",
                          "Name": "Blue Train",
                          "Type": "MusicAlbum",
                          "AlbumArtist": "John Coltrane",
                          "Artists": ["John Coltrane"],
                          "ProductionYear": 1957,
                          "PrimaryImageAspectRatio": 1.0,
                          "ImageTags": {"Primary": "img-alb-1"},
                          "UserData": {"IsFavorite": true}
                        }
                      ]
                    }
                    """.trimIndent(),
                ),
        )

        val page = repository.getMusicAlbums(
            config = config,
            parentId = "lib-music",
            albumArtistId = "art-1",
            favoritesOnly = true,
            searchTerm = "Blue",
            sortBy = "DateCreated",
            sortOrder = "Descending",
            startIndex = 5,
            limit = 25,
        ).getOrThrow()

        assertEquals(1, page.totalRecordCount)
        val album = page.items.single()
        assertEquals("alb-1", album.id)
        assertTrue(album.isMusicAlbum)
        assertFalse(album.isAudio)
        assertEquals("John Coltrane", album.albumArtist)
        assertEquals(listOf("John Coltrane"), album.artists)
        assertEquals(1957, album.productionYear)
        assertTrue(album.isFavorite)
        assertEquals("img-alb-1", album.primaryImageTag)
        assertTrue(album.hasPrimaryImage)

        val req = server.takeRequest()
        assertEquals("/Users/user-music-1/Items", req.requestUrl?.encodedPath)
        assertEquals("lib-music", req.requestUrl?.queryParameter("ParentId"))
        assertEquals(JellyfinVodItem.TYPE_MUSIC_ALBUM, req.requestUrl?.queryParameter("IncludeItemTypes"))
        assertEquals("art-1", req.requestUrl?.queryParameter("AlbumArtistIds"))
        assertEquals("IsFavorite", req.requestUrl?.queryParameter("Filters"))
        assertEquals("Blue", req.requestUrl?.queryParameter("SearchTerm"))
        assertEquals("DateCreated", req.requestUrl?.queryParameter("SortBy"))
        assertEquals("Descending", req.requestUrl?.queryParameter("SortOrder"))
        assertEquals("5", req.requestUrl?.queryParameter("StartIndex"))
        assertEquals("25", req.requestUrl?.queryParameter("Limit"))
        val fields = req.requestUrl?.queryParameter("Fields").orEmpty()
        assertTrue(fields.contains("Artists"))
        assertTrue(fields.contains("AlbumArtist"))
        assertTrue(fields.contains("AlbumId"))
        assertTrue(fields.contains("Album"))
        assertTrue(fields.contains("UserData"))
        assertTrue(fields.contains("MediaSources"))
    }

    @Test
    fun getMusicArtistsAndPlaylists_mapTypesCorrectly() = runBlocking {
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody(
                    """
                    {
                      "TotalRecordCount": 1,
                      "Items": [
                        {
                          "Id": "art-1",
                          "Name": "Bill Evans",
                          "Type": "MusicArtist",
                          "ImageTags": {"Primary": "art-tag-1"}
                        }
                      ]
                    }
                    """.trimIndent(),
                ),
        )
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody(
                    """
                    {
                      "TotalRecordCount": 1,
                      "Items": [
                        {
                          "Id": "pl-1",
                          "Name": "Late Night Jazz",
                          "Type": "Playlist",
                          "ChildCount": 14,
                          "RunTimeTicks": 36000000000
                        }
                      ]
                    }
                    """.trimIndent(),
                ),
        )

        val artists = repository.getMusicArtists(config, parentId = "lib-music").getOrThrow()
        assertEquals(1, artists.items.size)
        assertTrue(artists.items[0].isMusicArtist)
        assertEquals("art-tag-1", artists.items[0].primaryImageTag)

        val playlists = repository.getPlaylists(config).getOrThrow()
        assertEquals(1, playlists.items.size)
        assertTrue(playlists.items[0].isPlaylist)
        assertEquals(14, playlists.items[0].childCount)

        val req1 = server.takeRequest()
        assertEquals(JellyfinVodItem.TYPE_MUSIC_ARTIST, req1.requestUrl?.queryParameter("IncludeItemTypes"))
        val req2 = server.takeRequest()
        assertEquals(JellyfinVodItem.TYPE_PLAYLIST, req2.requestUrl?.queryParameter("IncludeItemTypes"))
    }

    @Test
    fun getMusicTracksAndAlbumTracks_mapAudioMetadataAndFallbackArtwork() = runBlocking {
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody(
                    """
                    {
                      "TotalRecordCount": 1,
                      "Items": [
                        {
                          "Id": "trk-1",
                          "Name": "Moment's Notice",
                          "Type": "Audio",
                          "Artists": ["John Coltrane", "Lee Morgan"],
                          "AlbumArtist": "John Coltrane",
                          "AlbumId": "alb-1",
                          "Album": "Blue Train",
                          "AlbumPrimaryImageTag": "alb-img-1",
                          "IndexNumber": 2,
                          "ParentIndexNumber": 1,
                          "RunTimeTicks": 5500000000,
                          "UserData": {"IsFavorite": false, "Played": true},
                          "MediaSources": [
                            {
                              "Id": "ms-trk-1",
                              "Bitrate": 2822400,
                              "MediaStreams": [
                                {
                                  "Index": 0,
                                  "Type": "Audio",
                                  "Codec": "flac",
                                  "Channels": 2,
                                  "BitDepth": 24,
                                  "SampleRate": 96000,
                                  "BitRate": 2822400,
                                  "IsDefault": true
                                }
                              ]
                            }
                          ]
                        }
                      ]
                    }
                    """.trimIndent(),
                ),
        )
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody("""{"TotalRecordCount": 1, "Items": [{"Id": "trk-2", "Name": "Locomotion", "Type": "Audio", "IndexNumber": 3}]}"""),
        )

        val tracksPage = repository.getMusicTracks(config, albumId = "alb-1", artistId = "art-1").getOrThrow()
        val track = tracksPage.items.single()
        assertTrue(track.isAudio)
        assertEquals(listOf("John Coltrane", "Lee Morgan"), track.artists)
        assertEquals("John Coltrane, Lee Morgan", track.displayArtist)
        assertEquals("John Coltrane", track.albumArtist)
        assertEquals("alb-1", track.albumId)
        assertEquals("Blue Train", track.albumName)
        assertEquals("alb-img-1", track.albumPrimaryImageTag)
        assertNull(track.primaryImageTag)
        assertFalse(track.hasPrimaryImage)
        assertEquals("alb-1", track.effectiveArtworkItemId)
        assertEquals(2, track.indexNumber)
        assertEquals(1, track.parentIndexNumber)
        assertEquals(550_000L, track.durationMs)
        assertEquals("flac", track.audioCodec)
        assertEquals(24, track.bitDepth)
        assertEquals(96000, track.sampleRate)
        assertEquals(2, track.channels)
        assertEquals(2822400, track.audioBitrate)

        val albumTracks = repository.getAlbumTracks(config, "alb-1").getOrThrow()
        assertEquals(listOf("trk-2"), albumTracks.map { it.id })

        val reqTracks = server.takeRequest()
        assertEquals("alb-1", reqTracks.requestUrl?.queryParameter("AlbumIds"))
        assertEquals("art-1", reqTracks.requestUrl?.queryParameter("ArtistIds"))
        assertEquals(JellyfinVodItem.TYPE_AUDIO, reqTracks.requestUrl?.queryParameter("IncludeItemTypes"))

        val reqAlbumTracks = server.takeRequest()
        assertEquals("alb-1", reqAlbumTracks.requestUrl?.queryParameter("AlbumIds"))
        assertEquals("ParentIndexNumber,IndexNumber,SortName", reqAlbumTracks.requestUrl?.queryParameter("SortBy"))
        assertEquals("Ascending", reqAlbumTracks.requestUrl?.queryParameter("SortOrder"))
    }

    @Test
    fun getArtistAlbums_getPlaylistItems_and_getRecentlyPlayedAudio_queryExpectedEndpoints() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(200).setBody("""{"Items":[{"Id":"alb-9","Name":"Waltz for Debby","Type":"MusicAlbum"}]}"""))
        server.enqueue(MockResponse().setResponseCode(200).setBody("""{"Items":[{"Id":"trk-9","Name":"My Foolish Heart","Type":"Audio"}]}"""))
        server.enqueue(MockResponse().setResponseCode(200).setBody("""{"Items":[{"Id":"trk-10","Name":"Nardis","Type":"Audio"}]}"""))

        val artistAlbums = repository.getArtistAlbums(config, "art-bill").getOrThrow()
        assertEquals(listOf("alb-9"), artistAlbums.map { it.id })

        val playlistItems = repository.getPlaylistItems(config, "pl-9", startIndex = 0, limit = 50).getOrThrow()
        assertEquals(listOf("trk-9"), playlistItems.map { it.id })

        val recentAudio = repository.getRecentlyPlayedAudio(config, parentId = "lib-music", limit = 15).getOrThrow()
        assertEquals(listOf("trk-10"), recentAudio.map { it.id })

        val reqArtistAlbums = server.takeRequest()
        assertEquals("/Users/user-music-1/Items", reqArtistAlbums.requestUrl?.encodedPath)
        assertEquals("art-bill", reqArtistAlbums.requestUrl?.queryParameter("AlbumArtistIds"))
        assertEquals(JellyfinVodItem.TYPE_MUSIC_ALBUM, reqArtistAlbums.requestUrl?.queryParameter("IncludeItemTypes"))

        val reqPlaylist = server.takeRequest()
        assertEquals("/Playlists/pl-9/Items", reqPlaylist.requestUrl?.encodedPath)
        assertEquals("user-music-1", reqPlaylist.requestUrl?.queryParameter("UserId"))
        assertEquals("50", reqPlaylist.requestUrl?.queryParameter("Limit"))

        val reqRecent = server.takeRequest()
        assertEquals("lib-music", reqRecent.requestUrl?.queryParameter("ParentId"))
        assertEquals(JellyfinVodItem.TYPE_AUDIO, reqRecent.requestUrl?.queryParameter("IncludeItemTypes"))
        assertEquals("IsPlayed", reqRecent.requestUrl?.queryParameter("Filters"))
        assertEquals("DatePlayed", reqRecent.requestUrl?.queryParameter("SortBy"))
        assertEquals("Descending", reqRecent.requestUrl?.queryParameter("SortOrder"))
        assertEquals("15", reqRecent.requestUrl?.queryParameter("Limit"))
    }

    @Test
    fun getAudioLyrics_parsesSyncedLinesAndHandles404AndErrors() = runBlocking {
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody(
                    """
                    {
                      "Metadata": {"Artist": "Artist", "Title": "Song", "IsSynced": true},
                      "Lyrics": [
                        {"Start": 15000000, "Text": "First line"},
                        {"Start": 42500000, "Text": "Second line"},
                        {"Text": "Unsynced line"}
                      ]
                    }
                    """.trimIndent(),
                ),
        )
        server.enqueue(MockResponse().setResponseCode(404).setBody("{}"))
        server.enqueue(MockResponse().setResponseCode(200).setBody("{}"))
        server.enqueue(MockResponse().setResponseCode(500).setBody("""{"Message":"Internal failure"}"""))

        val lines = repository.getAudioLyrics(config, "trk-1").getOrThrow()
        assertEquals(3, lines.size)
        assertEquals(15_000_000L, lines[0].startTicks)
        assertEquals(1_500L, lines[0].startMs)
        assertEquals("First line", lines[0].text)
        assertEquals(4_250L, lines[1].startMs)
        assertNull(lines[2].startTicks)
        assertNull(lines[2].startMs)
        assertEquals("Unsynced line", lines[2].text)

        val notFound = repository.getAudioLyrics(config, "trk-missing")
        assertTrue(notFound.isSuccess)
        assertTrue(notFound.getOrThrow().isEmpty())

        val emptyObj = repository.getAudioLyrics(config, "trk-empty")
        assertTrue(emptyObj.isSuccess)
        assertTrue(emptyObj.getOrThrow().isEmpty())

        val serverErr = repository.getAudioLyrics(config, "trk-err")
        assertTrue(serverErr.isFailure)
        assertEquals(500, (serverErr.exceptionOrNull() as? JellyfinApiException)?.statusCode)

        val req1 = server.takeRequest()
        assertEquals("GET", req1.method)
        assertEquals("/Audio/trk-1/Lyrics", req1.requestUrl?.encodedPath)
    }

    @Test
    fun setItemFavorite_postsAndDeletesFavoriteItems() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(200).setBody("""{"IsFavorite":true}"""))
        server.enqueue(MockResponse().setResponseCode(204))

        val added = repository.setItemFavorite(config, "trk-1", isFavorite = true).getOrThrow()
        assertTrue(added)

        val removed = repository.setItemFavorite(config, "trk-1", isFavorite = false).getOrThrow()
        assertFalse(removed)

        val reqPost = server.takeRequest()
        assertEquals("POST", reqPost.method)
        assertEquals("/Users/user-music-1/FavoriteItems/trk-1", reqPost.requestUrl?.encodedPath)

        val reqDelete = server.takeRequest()
        assertEquals("DELETE", reqDelete.method)
        assertEquals("/Users/user-music-1/FavoriteItems/trk-1", reqDelete.requestUrl?.encodedPath)
    }

    @Test
    fun resolveAudioPlayback_directPlayAndTranscodeFallbacks() = runBlocking {
        // 1. DirectPlay static /Audio/{id}/stream
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody(
                    """
                    {
                      "PlaySessionId": "ps-aud-1",
                      "MediaSources": [
                        {
                          "Id": "ms-aud-1",
                          "SupportsDirectPlay": true,
                          "SupportsDirectStream": true,
                          "SupportsTranscoding": true,
                          "MediaStreams": [
                            {
                              "Index": 0,
                              "Type": "Audio",
                              "Codec": "flac",
                              "Channels": 2,
                              "BitDepth": 24,
                              "SampleRate": 192000,
                              "BitRate": 5400000,
                              "IsDefault": true
                            }
                          ]
                        }
                      ]
                    }
                    """.trimIndent(),
                ),
        )
        // 2. HLS transcode fallback
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody(
                    """
                    {
                      "PlaySessionId": "ps-aud-hls",
                      "MediaSources": [
                        {
                          "Id": "ms-aud-hls",
                          "SupportsDirectPlay": false,
                          "SupportsDirectStream": false,
                          "SupportsTranscoding": true,
                          "TranscodingUrl": "/Audio/a-2/main.m3u8?PlaySessionId=ps-aud-hls"
                        }
                      ]
                    }
                    """.trimIndent(),
                ),
        )
        // 3. Progressive MP3 HTTP transcode fallback
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody(
                    """
                    {
                      "PlaySessionId": "ps-aud-mp3",
                      "MediaSources": [
                        {
                          "Id": "ms-aud-mp3",
                          "SupportsDirectPlay": false,
                          "SupportsDirectStream": false,
                          "SupportsTranscoding": true,
                          "TranscodingUrl": "/Audio/a-3/stream.mp3?PlaySessionId=ps-aud-mp3"
                        }
                      ]
                    }
                    """.trimIndent(),
                ),
        )

        val direct = repository.resolveAudioPlayback(config, "a-1", startPositionTicks = 12345L).getOrThrow()
        assertTrue(direct.isDirectPlay)
        assertEquals(JellyfinPlaybackMethod.DIRECT_PLAY, direct.playMethod)
        assertFalse(direct.isHls)
        assertEquals(
            "${config.url}/Audio/a-1/stream?Static=true&MediaSourceId=ms-aud-1&PlaySessionId=ps-aud-1",
            direct.streamUrl,
        )
        assertEquals(1, direct.audioStreams.size)
        assertEquals("flac", direct.audioStreams[0].codec)
        assertEquals(24, direct.audioStreams[0].bitDepth)
        assertEquals(192000, direct.audioStreams[0].sampleRate)
        assertEquals(5400000, direct.audioStreams[0].bitRate)

        val hls = repository.resolveAudioPlayback(config, "a-2").getOrThrow()
        assertFalse(hls.isDirectPlay)
        assertEquals(JellyfinPlaybackMethod.TRANSCODE, hls.playMethod)
        assertTrue(hls.isHls)
        assertEquals("${config.url}/Audio/a-2/main.m3u8?PlaySessionId=ps-aud-hls", hls.streamUrl)

        val mp3 = repository.resolveAudioPlayback(config, "a-3").getOrThrow()
        assertFalse(mp3.isDirectPlay)
        assertEquals(JellyfinPlaybackMethod.TRANSCODE, mp3.playMethod)
        assertFalse(mp3.isHls)
        assertEquals("${config.url}/Audio/a-3/stream.mp3?PlaySessionId=ps-aud-mp3", mp3.streamUrl)

        val req1 = server.takeRequest()
        assertEquals("/Items/a-1/PlaybackInfo", req1.requestUrl?.encodedPath)
        assertEquals("12345", req1.requestUrl?.queryParameter("StartTimeTicks"))
        val reqBody = req1.body.readUtf8()
        assertTrue(reqBody.contains("Honorebi Android TV Audio"))
        assertTrue(reqBody.contains("\"Type\":\"Audio\""))
        assertTrue(reqBody.contains("flac"))
        assertTrue(reqBody.contains("dsf"))
    }

    @Test
    fun musicMethods_rejectBlankIdsCleanly() = runBlocking {
        assertTrue(repository.getAlbumTracks(config, "   ").isFailure)
        assertTrue(repository.getArtistAlbums(config, "").isFailure)
        assertTrue(repository.getPlaylistItems(config, " ").isFailure)
        assertTrue(repository.getAudioLyrics(config, "").isFailure)
        assertTrue(repository.setItemFavorite(config, "", true).isFailure)
        assertTrue(repository.resolveAudioPlayback(config, "  ").isFailure)
        assertEquals(0, server.requestCount)
    }
}
