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
        assertEquals("BEATLESS - S01E01", projected.first().program.title)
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
}
