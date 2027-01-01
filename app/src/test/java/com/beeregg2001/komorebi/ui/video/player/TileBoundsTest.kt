package com.beeregg2001.komorebi.ui.video.player

import com.beeregg2001.komorebi.data.model.ThumbnailInfo
import com.beeregg2001.komorebi.data.model.ThumbnailRepresentative
import com.beeregg2001.komorebi.data.model.TileInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TileBoundsTest {
    @Test
    fun chapterBoundaryAndEndUseLocalCoordinates() {
        val tile = TileInfo(7680, 6210, 480, 270, 16, 23, 5.0, 781)
        val info = ThumbnailInfo(2, tile, listOf(0, 360, 720), ThumbnailRepresentative(7))
        val url = "https://example.test/thumbnail/tiled"
        assertEquals(TileAddress("$url?chapter=0&revision=7", 7, 22), info.tileAddress(url, 359))
        assertEquals(TileAddress("$url?chapter=1&revision=7", 0, 0), info.tileAddress(url, 360))
        assertEquals(TileAddress("$url?chapter=2&revision=7", 12, 3), info.tileAddress(url, 781))
        assertEquals(TileAddress(url, 8, 22), ThumbnailInfo(1, tile).tileAddress(url, 360))
    }

    @Test
    fun resolvesTileWithoutAllocatingACroppedBitmap() {
        assertEquals(
            TileBounds(left = 640, top = 180, width = 320, height = 180),
            tileBoundsFor(
                col = 2,
                row = 1,
                tileWidth = 320,
                tileHeight = 180,
                sheetWidth = 1280,
                sheetHeight = 720,
            ),
        )
    }

    @Test
    fun rejectsInvalidOrOutOfBoundsTiles() {
        assertNull(tileBoundsFor(-1, 0, 320, 180, 1280, 720))
        assertNull(tileBoundsFor(4, 0, 320, 180, 1280, 720))
        assertNull(tileBoundsFor(0, 4, 320, 180, 1280, 720))
        assertNull(tileBoundsFor(0, 0, 0, 180, 1280, 720))
    }
}
