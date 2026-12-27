package com.beeregg2001.komorebi.data.repository.jellyfin

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinChannelDto
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinMediaSourceDto
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinMediaStreamDto
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinProgramDto
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinUserDataDto
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinVodItem
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinVodItemDto
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.Instant

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [28])
class JellyfinDtoMapperTest {

    private lateinit var mapper: JellyfinDtoMapper

    @Before
    fun setUp() {
        mapper = JellyfinDtoMapper(ApplicationProvider.getApplicationContext())
    }

    @Test
    fun stripChannelPrefix_trimsAndRemovesPrefixOnce() {
        assertEquals("ch-42", JellyfinDtoMapper.stripChannelPrefix("  jellyfin-ch-42  "))
        assertEquals("ch-42", JellyfinDtoMapper.stripChannelPrefix("ch-42"))
        assertEquals("", JellyfinDtoMapper.stripChannelPrefix("jellyfin-"))
    }

    @Test
    fun sortChannels_sortsCctvNumericallyAndPlusAfterBasePreservingOtherPositions() {
        val input = listOf(
            JellyfinChannelDto(id = "a", name = "CCTV-13"),
            JellyfinChannelDto(id = "b", name = "NHK World"),
            JellyfinChannelDto(id = "c", name = "CCTV-5+"),
            JellyfinChannelDto(id = "d", name = "CCTV-2"),
            JellyfinChannelDto(id = "e", name = "BBC News"),
            JellyfinChannelDto(id = "f", name = "CCTV-5"),
        )

        val sorted = JellyfinDtoMapper.sortChannels(input)
        assertEquals(
            listOf("CCTV-2", "NHK World", "CCTV-5", "CCTV-5+", "BBC News", "CCTV-13"),
            sorted.map { it.name },
        )
    }

    @Test
    fun mapChannel_handlesActiveExpiredMismatchedProgramAndFallbacks() {
        val now = Instant.parse("2026-12-17T07:30:00Z")

        assertNull(mapper.mapChannel(JellyfinChannelDto(id = "  "), now))

        val minimal = mapper.mapChannel(JellyfinChannelDto(id = "ch-1", name = " ", number = ""), now)!!
        assertEquals("jellyfin-ch-1", minimal.id)
        assertEquals("--", minimal.channelNumber)
        assertTrue(minimal.name.isNotBlank())
        assertEquals(JellyfinDtoMapper.CHANNEL_TYPE_IPTV, minimal.type)
        assertEquals(JellyfinDtoMapper.CHANNEL_SOURCE_JELLYFIN, minimal.source)
        assertNull(minimal.programPresent)

        val active = mapper.mapChannel(
            JellyfinChannelDto(
                id = "ch-2",
                name = "Test",
                sortName = "202",
                currentProgram = JellyfinProgramDto(
                    id = "p-1",
                    channelId = "ch-2",
                    name = "Now Playing",
                    startDate = "2026-12-17T07:00:00Z",
                    endDate = "2026-12-17T08:00:00Z",
                    genres = listOf("News", " "),
                ),
            ),
            now,
        )!!
        assertEquals("202", active.channelNumber)
        assertNotNull(active.programPresent)
        assertEquals("jellyfin-p-1", active.programPresent?.id)
        assertEquals(1, active.programPresent?.genres?.size)

        val mismatched = mapper.mapChannel(
            JellyfinChannelDto(
                id = "ch-3",
                name = "Other",
                currentProgram = JellyfinProgramDto(
                    id = "p-2",
                    channelId = "different-ch",
                    name = "Wrong Channel",
                    startDate = "2026-12-17T07:00:00Z",
                    endDate = "2026-12-17T08:00:00Z",
                ),
            ),
            now,
        )!!
        assertNull(mismatched.programPresent)
    }

    @Test
    fun mapProgramAndEpgProgram_rejectInvalidDatesAndMissingIds() {
        assertNull(mapper.mapProgram(JellyfinProgramDto(id = "")))
        assertNull(
            mapper.mapProgram(
                JellyfinProgramDto(
                    id = "p-bad",
                    startDate = "2026-12-17T08:00:00Z",
                    endDate = "2026-12-17T07:00:00Z",
                ),
            ),
        )
        assertNull(
            mapper.mapProgram(
                JellyfinProgramDto(
                    id = "p-same",
                    startDate = "2026-12-17T08:00:00Z",
                    endDate = "2026-12-17T08:00:00Z",
                ),
            ),
        )
        assertNull(
            mapper.mapEpgProgram(
                JellyfinProgramDto(
                    id = "p-no-ch",
                    channelId = " ",
                    startDate = "2026-12-17T07:00:00Z",
                    endDate = "2026-12-17T08:00:00Z",
                ),
            ),
        )

        val epg = mapper.mapEpgProgram(
            JellyfinProgramDto(
                id = "p-ok",
                channelId = "ch-ok",
                name = " ",
                overview = "Desc",
                startDate = "2026-12-17T07:00:00+09:00",
                endDate = "2026-12-17T07:45:00+09:00",
                genres = listOf("Drama", ""),
            ),
        )!!
        assertEquals("jellyfin-p-ok", epg.id)
        assertEquals("jellyfin-ch-ok", epg.channel_id)
        assertEquals(2700, epg.duration)
        assertTrue(epg.title.isNotBlank())
        assertEquals(1, epg.genres?.size)
        assertEquals("Drama", epg.genres?.firstOrNull()?.major)
    }

    @Test
    fun mapVodItem_resolvesArtworkLogoAudioAndClampsNegativeTicks() {
        assertNull(mapper.mapVodItem(JellyfinVodItemDto(id = " ")))

        val dto = JellyfinVodItemDto(
            id = "ep-1",
            name = "Episode 1",
            type = null,
            seriesId = "ser-1",
            parentLogoItemId = "parent-logo-1",
            parentLogoImageTag = "tag-pl",
            imageTags = mapOf("Primary" to " p-tag ", "Banner" to "b-tag"),
            backdropImageTags = listOf(" "),
            artists = listOf(" Artist A ", ""),
            album = " Album X ",
            albumPrimaryImageTag = " alb-tag ",
            userData = JellyfinUserDataDto(playbackPositionTicks = -500L, played = true, isFavorite = true),
            mediaSources = listOf(
                JellyfinMediaSourceDto(
                    runTimeTicks = 12_000_000L,
                    bitrate = 128_000L,
                    mediaStreams = listOf(
                        JellyfinMediaStreamDto(type = "Video", codec = "h264"),
                        JellyfinMediaStreamDto(type = "Audio", codec = "aac", isDefault = false, bitRate = 192_000),
                        JellyfinMediaStreamDto(type = "Audio", codec = "flac", isDefault = true, bitDepth = 24, sampleRate = 96_000, channels = 2),
                    ),
                ),
            ),
        )
        val mapped = mapper.mapVodItem(dto)!!
        assertEquals(JellyfinVodItem.TYPE_VIDEO, mapped.type)
        assertTrue(mapped.hasPrimaryImage)
        assertEquals("p-tag", mapped.primaryImageTag)
        assertFalse(mapped.hasBackdropImage)
        assertTrue(mapped.hasLogoImage)
        assertTrue(mapped.hasBannerImage)
        assertEquals("parent-logo-1", mapped.logoItemId)
        assertEquals(0L, mapped.playbackPositionTicks)
        assertEquals(12_000_000L, mapped.runTimeTicks)
        assertEquals(listOf("Artist A"), mapped.artists)
        assertEquals("Album X", mapped.albumName)
        assertEquals("alb-tag", mapped.albumPrimaryImageTag)
        assertEquals("flac", mapped.audioCodec)
        assertEquals(24, mapped.bitDepth)
        assertEquals(96_000, mapped.sampleRate)
        assertEquals(2, mapped.channels)
        assertEquals(128_000, mapped.audioBitrate)
        assertTrue(mapped.isFavorite)
        assertTrue(mapped.played)

        val ownLogo = mapper.mapVodItem(
            JellyfinVodItemDto(
                id = "ser-own",
                seriesId = "ser-other",
                parentLogoItemId = "parent-other",
                parentLogoImageTag = "tag-pl",
                imageTags = mapOf("Logo" to "own-logo"),
            ),
        )!!
        assertEquals("ser-own", ownLogo.logoItemId)
    }

    @Test
    fun resolveSubtitleStreamUrl_handlesDeliveryUrlExtensionsAndEmbeddedSubtitles() {
        val baseUrl = "http://jellyfin.local:8096".toHttpUrl()

        val withDelivery = mapper.resolveSubtitleStreamUrl(
            baseUrl = baseUrl,
            itemId = "m1",
            mediaSourceId = "ms1",
            stream = JellyfinMediaStreamDto(deliveryUrl = "/Videos/custom/sub.vtt"),
        )
        assertEquals("http://jellyfin.local:8096/Videos/custom/sub.vtt", withDelivery)

        val assUrl = mapper.resolveSubtitleStreamUrl(
            baseUrl = baseUrl,
            itemId = "m1",
            mediaSourceId = "ms1",
            stream = JellyfinMediaStreamDto(index = 3, codec = "ass"),
        )
        assertEquals("http://jellyfin.local:8096/Videos/m1/ms1/Subtitles/3/Stream.ass", assUrl)

        val srtUrl = mapper.resolveSubtitleStreamUrl(
            baseUrl = baseUrl,
            itemId = "m1",
            mediaSourceId = "ms1",
            stream = JellyfinMediaStreamDto(index = 4, codec = "subrip"),
        )
        assertEquals("http://jellyfin.local:8096/Videos/m1/ms1/Subtitles/4/Stream.srt", srtUrl)

        val extVttUrl = mapper.resolveSubtitleStreamUrl(
            baseUrl = baseUrl,
            itemId = "m1",
            mediaSourceId = "ms1",
            stream = JellyfinMediaStreamDto(index = 5, codec = "unknown", deliveryMethod = "External"),
        )
        assertEquals("http://jellyfin.local:8096/Videos/m1/ms1/Subtitles/5/Stream.vtt", extVttUrl)

        val embeddedPgs = mapper.resolveSubtitleStreamUrl(
            baseUrl = baseUrl,
            itemId = "m1",
            mediaSourceId = "ms1",
            stream = JellyfinMediaStreamDto(index = 6, codec = "pgssub", isExternal = false),
        )
        assertNull(embeddedPgs)
    }

    @Test
    fun parseInstant_parsesIsoAndReturnsNullForInvalid() {
        assertEquals(
            Instant.parse("2026-12-17T07:00:00Z"),
            mapper.parseInstant("2026-12-17T16:00:00+09:00"),
        )
        assertNull(mapper.parseInstant(null))
        assertNull(mapper.parseInstant(" "))
        assertNull(mapper.parseInstant("not-a-date"))
    }
}
