package com.beeregg2001.komorebi.ui.video.smb

import com.beeregg2001.komorebi.data.smb.SmbDirectoryReader
import com.beeregg2001.komorebi.data.smb.SmbItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SmbSiblingThumbnailTest {

    @Test
    fun `attaches sibling jpg jpeg webp png thumbnails to matching videos and folders`() {
        val items = listOf(
            SmbItem("Episode01.mp4", "smb://nas/rec/Episode01.mp4", false, 1000L, 1L),
            SmbItem("Episode01.jpg", "smb://nas/rec/Episode01.jpg", false, 100L, 1L),
            SmbItem("Episode02.ts", "smb://nas/rec/Episode02.ts", false, 2000L, 2L),
            SmbItem("Episode02.ts.png", "smb://nas/rec/Episode02.ts.png", false, 120L, 2L),
            SmbItem("Episode03.mkv", "smb://nas/rec/Episode03.mkv", false, 3000L, 3L),
            SmbItem("episode03.PNG", "smb://nas/rec/episode03.PNG", false, 130L, 3L),
            SmbItem("episode03.webp", "smb://nas/rec/episode03.webp", false, 110L, 3L),
            SmbItem("AnimeDir", "smb://nas/rec/AnimeDir/", true, 0L, 4L),
            SmbItem("AnimeDir.jpeg", "smb://nas/rec/AnimeDir.jpeg", false, 90L, 4L),
            SmbItem("NoThumb.mp4", "smb://nas/rec/NoThumb.mp4", false, 4000L, 5L),
        )

        val result = SmbDirectoryReader.attachSiblingThumbnails(items).associateBy { it.name }

        assertEquals("smb://nas/rec/Episode01.jpg", result["Episode01.mp4"]?.thumbnailUrl)
        assertEquals("smb://nas/rec/Episode02.ts.png", result["Episode02.ts"]?.thumbnailUrl)
        // webp has higher priority than png
        assertEquals("smb://nas/rec/episode03.webp", result["Episode03.mkv"]?.thumbnailUrl)
        assertEquals("smb://nas/rec/AnimeDir.jpeg", result["AnimeDir"]?.thumbnailUrl)
        assertNull(result["NoThumb.mp4"]?.thumbnailUrl)
        // Image files must not self-attach
        assertNull(result["Episode01.jpg"]?.thumbnailUrl)
    }

    @Test
    fun `prefers exact full-filename sidecar over stem match`() {
        val items = listOf(
            SmbItem("Movie.mp4", "smb://nas/rec/Movie.mp4", false, 1000L, 1L),
            SmbItem("Movie.mp4.png", "smb://nas/rec/Movie.mp4.png", false, 100L, 1L),
            SmbItem("Movie.jpg", "smb://nas/rec/Movie.jpg", false, 100L, 1L),
        )

        val result = SmbDirectoryReader.attachSiblingThumbnails(items).associateBy { it.name }
        assertEquals("smb://nas/rec/Movie.mp4.png", result["Movie.mp4"]?.thumbnailUrl)
    }
}
