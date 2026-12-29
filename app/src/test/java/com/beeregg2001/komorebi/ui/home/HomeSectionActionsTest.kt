package com.beeregg2001.komorebi.ui.home

import com.beeregg2001.komorebi.data.api.jellyfin.resolveJellyfinSeriesTarget
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinVodItem
import com.beeregg2001.komorebi.data.model.Channel
import com.beeregg2001.komorebi.viewmodel.SeriesInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class HomeSectionActionsTest {

    private val sampleGroupedSeries = mapOf(
        "アニメ・特撮" to listOf(
            SeriesInfo(
                seriesId = 42,
                displayTitle = "葬送のフリーレン",
                searchKeyword = "series:42",
                programCount = 28,
                representativeVideoId = 1001,
            ),
            SeriesInfo(
                seriesId = 77,
                displayTitle = "薬屋のひとりごと",
                searchKeyword = "series:77",
                programCount = 24,
                representativeVideoId = 2001,
            ),
        ),
    )

    @Test
    fun resolveSeriesJumpTarget_prefersExplicitSeriesIdAndName() {
        val target = resolveSeriesJumpTarget(
            rawTitle = "葬送のフリーレン 第28話",
            explicitSeriesId = 42,
            explicitSeriesName = "葬送のフリーレン",
            groupedSeries = sampleGroupedSeries,
        )

        assertEquals(SeriesJumpTarget.BySeriesId(42, "葬送のフリーレン"), target)
    }

    @Test
    fun resolveSeriesJumpTarget_matchesNormalizedTitleAgainstGroupedSeries() {
        val target = resolveSeriesJumpTarget(
            rawTitle = "TVアニメ『葬送のフリーレン』 第12話「本物の勇者」[字]",
            explicitSeriesId = null,
            explicitSeriesName = null,
            groupedSeries = sampleGroupedSeries,
        )

        assertEquals(SeriesJumpTarget.BySeriesId(42, "葬送のフリーレン"), target)
    }

    @Test
    fun resolveSeriesJumpTarget_fallsBackToKeywordSearchWhenNotInSeriesMap() {
        val target = resolveSeriesJumpTarget(
            rawTitle = "【新】架空のドキュメンタリー 第1回",
            explicitSeriesId = null,
            explicitSeriesName = null,
            groupedSeries = sampleGroupedSeries,
        )

        assertEquals(
            SeriesJumpTarget.ByKeyword(
                query = "架空のドキュメンタリー",
                displayTitle = "架空のドキュメンタリー",
            ),
            target,
        )
    }

    @Test
    fun resolveSeriesJumpTarget_returnsNullForBlankOrUnknownTitle() {
        assertNull(resolveSeriesJumpTarget(rawTitle = null, groupedSeries = sampleGroupedSeries))
        assertNull(resolveSeriesJumpTarget(rawTitle = "   ", groupedSeries = sampleGroupedSeries))
    }

    @Test
    fun resolveJellyfinSeriesTarget_returnsSeriesDirectlyOrSynthesizesParentSeriesFromEpisode() {
        val series = JellyfinVodItem(
            id = "series-1",
            name = "Series A",
            type = JellyfinVodItem.TYPE_SERIES,
        )
        assertEquals(series, resolveJellyfinSeriesTarget(series))

        val episode = JellyfinVodItem(
            id = "ep-5",
            name = "Episode 5",
            type = JellyfinVodItem.TYPE_EPISODE,
            seriesId = "series-1",
            seriesName = "Series A",
            overview = "Summary",
        )
        val resolved = resolveJellyfinSeriesTarget(episode)
        assertEquals("series-1", resolved?.id)
        assertEquals("Series A", resolved?.name)
        assertEquals(JellyfinVodItem.TYPE_SERIES, resolved?.type)

        val movie = JellyfinVodItem(
            id = "movie-1",
            name = "Standalone Movie",
            type = JellyfinVodItem.TYPE_MOVIE,
        )
        assertNull(resolveJellyfinSeriesTarget(movie))
    }

    @Test
    fun resolveMatchingChannel_findsChannelAcrossBroadcastGroups() {
        val ch1 = Channel(
            id = "gr01",
            displayChannelId = "gr01",
            name = "テスト局1",
            channelNumber = "011",
            type = "GR",
            isWatchable = true,
            isDisplay = true,
            programPresent = null,
            programFollowing = null,
        )
        val ch2 = ch1.copy(id = "bs01", displayChannelId = "bs01", name = "BSテスト", type = "BS")
        val grouped = mapOf("GR" to listOf(ch1), "BS" to listOf(ch2))

        assertEquals(ch2, resolveMatchingChannel("bs01", grouped))
        assertNull(resolveMatchingChannel("missing", grouped))
        assertNull(resolveMatchingChannel(null, grouped))
    }
}
