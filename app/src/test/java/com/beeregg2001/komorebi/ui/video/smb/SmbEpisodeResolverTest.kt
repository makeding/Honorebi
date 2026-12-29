package com.beeregg2001.komorebi.ui.video.smb

import com.beeregg2001.komorebi.data.smb.SmbItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SmbEpisodeResolverTest {

    private fun video(name: String, dir: String = "smb://nas/anime/") = SmbItem(
        name = name,
        path = "$dir$name",
        isDirectory = false,
        size = 1_000_000L,
        lastModified = 1_700_000_000_000L,
    )

    private fun folder(name: String, dir: String = "smb://nas/anime/") = SmbItem(
        name = name,
        path = "$dir$name/",
        isDirectory = true,
        size = 0L,
        lastModified = 1_700_000_000_000L,
    )

    @Test
    fun parsesCommonAnimeAndTvEpisodePatterns() {
        assertEquals(
            SmbParsedEpisode(seriesKey = "frieren", season = 1, episode = 2.0),
            SmbEpisodeResolver.parseEpisode("Frieren.S01E02.1080p.mkv"),
        )
        assertEquals(
            SmbParsedEpisode(seriesKey = "dandadan", season = null, episode = 5.0),
            SmbEpisodeResolver.parseEpisode("Dandadan EP05 [1080p].mp4"),
        )
        assertEquals(
            SmbParsedEpisode(seriesKey = "呪術廻戦", season = null, episode = 12.0),
            SmbEpisodeResolver.parseEpisode("呪術廻戦 第12話.mp4"),
        )
        assertEquals(
            SmbParsedEpisode(seriesKey = "呪術廻戦", season = null, episode = 1.0),
            SmbEpisodeResolver.parseEpisode("呪術廻戦第０１話.mkv"),
        )
        assertEquals(
            SmbParsedEpisode(seriesKey = "bocchi the rock", season = null, episode = 8.0),
            SmbEpisodeResolver.parseEpisode("[SubsPlease] Bocchi the Rock - 08 (1080p) [x265].mkv"),
        )
        assertEquals(
            SmbParsedEpisode(seriesKey = "my show", season = null, episode = 3.0),
            SmbEpisodeResolver.parseEpisode("My Show [03][720p][x264].mkv"),
        )
        assertEquals(
            SmbParsedEpisode(seriesKey = "my show", season = null, episode = 0.0),
            SmbEpisodeResolver.parseEpisode("My Show EP00.mp4"),
        )
        val ova = SmbEpisodeResolver.parseEpisode("My Show - OVA1.mkv")
        assertTrue(ova.isSpecial)
        assertEquals("my show", ova.seriesKey)
        assertEquals(1.0, ova.episode!!, 0.001)
    }

    @Test
    fun sortsDirectoriesFirstAndGroupsBySeriesAndNaturalEpisodeOrder() {
        val items = listOf(
            video("ShowA EP10.mkv"),
            video("ShowB - 02 [1080p].mkv"),
            video("ShowA - OVA1.mkv"),
            folder("Season 10"),
            video("ShowA EP02.mkv"),
            video("ShowB - 01 [1080p].mkv"),
            folder("Season 2"),
            video("ShowA EP01.mkv"),
        )

        val sorted = SmbEpisodeResolver.sortByEpisode(items, ascending = true)
        assertEquals(
            listOf(
                "Season 2",
                "Season 10",
                "ShowA EP01.mkv",
                "ShowA EP02.mkv",
                "ShowA EP10.mkv",
                "ShowA - OVA1.mkv",
                "ShowB - 01 [1080p].mkv",
                "ShowB - 02 [1080p].mkv",
            ),
            sorted.map { it.name },
        )
        assertFalse(sorted[2].isDirectory)
    }

    @Test
    fun resolvesNextEpisodeWithinSameSeriesAndSkipsNonVideosOrOtherSeries() {
        val ep1 = video("[Group] Frieren - 01 [1080p].mkv")
        val ep2 = video("[Group] Frieren - 02 [1080p].mkv")
        val ep10 = video("[Group] Frieren - 10 [1080p].mkv")
        val ova = video("[Group] Frieren - OVA1.mkv")
        val otherSeries = video("OtherAnime - 01.mkv")
        val subtitle = video("Frieren - 02.ass").copy(name = "[Group] Frieren - 02 [1080p].ass")

        val folderItems = listOf(ep10, otherSeries, subtitle, ep2, ova, ep1)

        assertEquals(ep2, SmbEpisodeResolver.findNextEpisode(ep1, folderItems))
        assertEquals(ep10, SmbEpisodeResolver.findNextEpisode(ep2, folderItems))
        assertNull(SmbEpisodeResolver.findNextEpisode(ep10, folderItems))
    }

    @Test
    fun resolvesNextEpisodeAcrossSeasonBoundary() {
        val s1e12 = video("Anime S01E12.mkv")
        val s2e01 = video("Anime S02E01.mkv")
        val folderItems = listOf(s2e01, s1e12)

        assertEquals(s2e01, SmbEpisodeResolver.findNextEpisode(s1e12, folderItems))
        assertNull(SmbEpisodeResolver.findNextEpisode(s2e01, folderItems))
    }

    @Test
    fun returnsNullWhenCurrentFileHasNoEpisodeNumber() {
        val movie = video("Spirited Away (2001).mkv")
        val other = video("Anime EP01.mkv")
        assertNull(SmbEpisodeResolver.findNextEpisode(movie, listOf(movie, other)))
    }

    @Test
    fun sortByEpisodeDoesNotViolateTimSortContractWithMixedEmptyAndNamedSeriesKeys() {
        val items = buildList {
            for (i in 1..25) {
                add(video("[SubGroup] %02d.mp4".format(i)))
                add(video("%02d.mkv".format(i)))
                add(video("05_something - %02d.mp4".format(i)))
                add(video("Another Anime - %02d.mp4".format(i)))
                add(folder("Folder %02d".format(i)))
            }
            add(video("OVA おしゃぶりアナウンサー＃1.mp4"))
            add(video("1LDK＋J系 いきなり同居？密着！？初エッチ！！？.mp4"))
            add(video("Cherry & GAL’s↑↑.mp4"))
        }

        val asc = SmbEpisodeResolver.sortByEpisode(items, ascending = true)
        val desc = SmbEpisodeResolver.sortByEpisode(items, ascending = false)
        assertEquals(items.size, asc.size)
        assertEquals(items.size, desc.size)
    }
}
