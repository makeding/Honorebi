package com.beeregg2001.komorebi.data.repository

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.beeregg2001.komorebi.ui.video.smb.SmbItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [28])
class SmbWatchHistoryStoreTest {
    @Test
    fun savesResumesUpdatesThumbnailAndProjectsToHistoryProgram() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val store = SmbWatchHistoryStore(context)
        val item = SmbItem(
            name = "BEATLESS - S01E01.mkv",
            path = "smb://192.168.1.50:445/anime/BEATLESS - S01E01.mkv",
            isDirectory = false,
            size = 1024L,
            lastModified = 1000L,
        )

        // Below 5s threshold is not persisted
        store.saveProgress(item, 2_000L, 1_440_000L)
        assertEquals(0L, store.resumePositionMs(item.path))

        // Normal progress is persisted and resumable
        store.saveProgress(item, 125_000L, 1_440_000L)
        assertEquals(125_000L, store.resumePositionMs(item.path))

        // Thumbnail update persists and exposes existing file
        val thumbFile = File(context.cacheDir, "test_thumb.jpg").apply { writeBytes(byteArrayOf(1, 2, 3)) }
        store.updateThumbnail(item.path, thumbFile.absolutePath)

        val projected = store.toHistoryPrograms(store.historyFlow.value)
        assertEquals(1, projected.size)
        assertEquals("BEATLESS 第1期 第1話", projected.first().program.title)
        assertEquals(item.path, projected.first().smbPath)
        assertEquals(thumbFile.absolutePath, projected.first().smbThumbnailPath)
        assertEquals(125.0, projected.first().playback_position, 0.01)

        // Near-end playback resets resume position to 0 while keeping history entry
        store.saveProgress(item, 1_435_000L, 1_440_000L)
        assertEquals(0L, store.resumePositionMs(item.path))

        thumbFile.delete()
        val projectedWithoutFile = store.toHistoryPrograms(store.historyFlow.value)
        assertNull(projectedWithoutFile.first().smbThumbnailPath)
    }

    @Test
    fun removeByPathDeletesEntryAndThumbnailFiles() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val store = SmbWatchHistoryStore(context)
        val first = SmbItem(
            name = "movie_a.mp4",
            path = "smb://192.168.1.50:445/share/movie_a.mp4",
            isDirectory = false,
            size = 1024L,
            lastModified = 1000L,
        )
        val second = SmbItem(
            name = "movie_b.mp4",
            path = "smb://192.168.1.50:445/share/movie_b.mp4",
            isDirectory = false,
            size = 2048L,
            lastModified = 2000L,
        )
        val thumbA = com.beeregg2001.komorebi.ui.video.smb.SmbThumbnailCapturer
            .cacheFileFor(context, first.path)
            .apply { writeBytes(byteArrayOf(1, 2, 3)) }

        store.saveProgress(first, 60_000L, 600_000L, thumbA.absolutePath)
        store.saveProgress(second, 90_000L, 600_000L)
        assertEquals(2, store.historyFlow.value.size)

        store.removeByPath(first.path)

        assertEquals(listOf(second.path), store.historyFlow.value.map { it.path })
        org.junit.Assert.assertFalse(thumbA.exists())
        assertEquals(0L, store.resumePositionMs(first.path))
    }

    @Test
    fun noHistoryFolderBlocksSavingPurgesExistingAndInheritsSubfoldersOnly() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val store = SmbWatchHistoryStore(context)
        val secretFolder = "smb://192.168.1.50:445/share/secret/"
        val secretChild = SmbItem(
            name = "clip1.mp4",
            path = "smb://192.168.1.50:445/share/secret/clip1.mp4",
            isDirectory = false,
            size = 1024L,
            lastModified = 1000L,
        )
        val secretNested = SmbItem(
            name = "clip2.mp4",
            path = "smb://192.168.1.50:445/share/secret/sub/clip2.mp4",
            isDirectory = false,
            size = 1024L,
            lastModified = 1000L,
        )
        val siblingSimilarPrefix = SmbItem(
            name = "normal.mp4",
            path = "smb://192.168.1.50:445/share/secret2/normal.mp4",
            isDirectory = false,
            size = 1024L,
            lastModified = 1000L,
        )
        val existingThumb = com.beeregg2001.komorebi.ui.video.smb.SmbThumbnailCapturer
            .cacheFileFor(context, secretChild.path)
            .apply { writeBytes(byteArrayOf(9, 8, 7)) }

        store.saveProgress(secretChild, 30_000L, 300_000L, existingThumb.absolutePath)
        store.saveProgress(siblingSimilarPrefix, 45_000L, 300_000L)
        assertEquals(2, store.historyFlow.value.size)

        // Enabling no-history purges existing entries under that folder & cleans thumbnails
        val enabled = store.toggleNoHistoryFolder(secretFolder)
        org.junit.Assert.assertTrue(enabled)
        org.junit.Assert.assertFalse(existingThumb.exists())
        assertEquals(listOf(siblingSimilarPrefix.path), store.historyFlow.value.map { it.path })

        // New saves inside folder and subfolders are ignored, sibling folder still records
        org.junit.Assert.assertTrue(store.isHistoryDisabledForPath(secretChild.path))
        org.junit.Assert.assertTrue(store.isHistoryDisabledForPath(secretNested.path))
        org.junit.Assert.assertFalse(store.isHistoryDisabledForPath(siblingSimilarPrefix.path))

        store.saveProgress(secretNested, 50_000L, 300_000L)
        store.updateThumbnail(secretNested.path, "/tmp/ignored.jpg")
        assertEquals(0L, store.resumePositionMs(secretNested.path))
        assertEquals(1, store.historyFlow.value.size)

        // Toggling off re-enables saving
        val stillEnabled = store.toggleNoHistoryFolder(secretFolder)
        org.junit.Assert.assertFalse(stillEnabled)
        store.saveProgress(secretNested, 50_000L, 300_000L)
        assertEquals(50_000L, store.resumePositionMs(secretNested.path))
    }
}
