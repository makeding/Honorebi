package com.beeregg2001.komorebi.ui.epg

import android.app.Application
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import com.beeregg2001.komorebi.MainApplication
import com.beeregg2001.komorebi.data.model.EpgChannel
import com.beeregg2001.komorebi.data.model.EpgChannelWrapper
import com.beeregg2001.komorebi.data.model.EpgProgram
import com.beeregg2001.komorebi.ui.components.GlobalToast
import com.beeregg2001.komorebi.ui.epg.engine.UiChannel
import com.beeregg2001.komorebi.ui.epg.engine.UiProgram
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [28])
class EpgOptimizationAndCacheTest {

    @get:Rule
    val compose = createComposeRule()

    @Test
    fun collectViewportGuideImageUrlsFetchesOnlyProgramsNearVisibleViewport() {
        fun makeChannel(colIndex: Int): UiChannel {
            val channel = EpgChannel(
                id = "gr$colIndex",
                display_channel_id = "gr0$colIndex",
                name = "CH $colIndex",
                channel_number = "0$colIndex",
                type = "GR",
            )
            fun prog(id: String, title: String, start: String, end: String, dur: Int, img: String) = EpgProgram(
                id = id,
                channel_id = channel.id,
                title = title,
                description = "",
                detail = null,
                start_time = start,
                end_time = end,
                duration = dur,
                is_free = true,
                genres = null,
                video_type = null,
                audio_type = null,
                audio_sampling_rate = null,
                gguideImageUrl = img,
            )
            val topProg = prog(
                "p_${colIndex}_top", "Top",
                "2026-01-01T04:00:00+09:00", "2026-01-01T05:00:00+09:00", 3600,
                "https://img.test/col${colIndex}_top.jpg",
            )
            val farBottomProg = prog(
                "p_${colIndex}_far", "Far",
                "2026-01-01T20:00:00+09:00", "2026-01-01T21:00:00+09:00", 3600,
                "https://img.test/col${colIndex}_far.jpg",
            )
            val tinyProg = prog(
                "p_${colIndex}_tiny", "Tiny",
                "2026-01-01T05:00:00+09:00", "2026-01-01T05:05:00+09:00", 300,
                "https://img.test/col${colIndex}_tiny.jpg",
            )
            return UiChannel(
                wrapper = EpgChannelWrapper(channel, listOf(topProg, tinyProg, farBottomProg)),
                uiPrograms = listOf(
                    UiProgram(topProg, topY = 0f, height = 200f, isEmpty = false, endTimeMs = 0L),
                    UiProgram(tinyProg, topY = 200f, height = 40f, isEmpty = false, endTimeMs = 0L),
                    UiProgram(farBottomProg, topY = 3000f, height = 200f, isEmpty = false, endTimeMs = 0L),
                ),
            )
        }

        val channels = (0 until 12).map { makeChannel(it) }
        val urls = collectViewportGuideImageUrls(
            uiChannels = channels,
            scrollX = 0f,
            scrollY = 0f,
            viewportWidthPx = 1000f,
            viewportHeightPx = 600f,
            timeAxisWidthPx = 60f,
            channelWidthPx = 200f,
            headerHeightPx = 45f,
        )

        // Columns 0..4 are visible + 1 margin -> column 5 included, columns 8..11 excluded.
        assertTrue("https://img.test/col0_top.jpg" in urls)
        assertTrue("https://img.test/col5_top.jpg" in urls)
        assertFalse("https://img.test/col9_top.jpg" in urls)
        // Programs far outside vertical viewport or too short for an image slot are excluded.
        assertFalse("https://img.test/col0_far.jpg" in urls)
        assertFalse("https://img.test/col0_tiny.jpg" in urls)
    }

    @Test
    fun imageMemoryCacheScalesWithLowRamAndMemoryClass() {
        assertEquals(
            MainApplication.LOW_RAM_IMAGE_MEMORY_CACHE_SIZE_BYTES,
            MainApplication.computeImageMemoryCacheSizeBytes(isLowRamDevice = true, memoryClassMb = 512),
        )
        assertEquals(
            MainApplication.LOW_RAM_IMAGE_MEMORY_CACHE_SIZE_BYTES,
            MainApplication.computeImageMemoryCacheSizeBytes(isLowRamDevice = false, memoryClassMb = 128),
        )
        assertEquals(
            MainApplication.STANDARD_IMAGE_MEMORY_CACHE_SIZE_BYTES,
            MainApplication.computeImageMemoryCacheSizeBytes(isLowRamDevice = false, memoryClassMb = 192),
        )
        assertEquals(
            MainApplication.MEDIUM_IMAGE_MEMORY_CACHE_SIZE_BYTES,
            MainApplication.computeImageMemoryCacheSizeBytes(isLowRamDevice = false, memoryClassMb = 256),
        )
        assertEquals(
            MainApplication.HIGH_IMAGE_MEMORY_CACHE_SIZE_BYTES,
            MainApplication.computeImageMemoryCacheSizeBytes(isLowRamDevice = false, memoryClassMb = 512),
        )
    }

    @Test
    fun globalToastRetainsLastMessageDuringExitAnimation() {
        val message = mutableStateOf<String?>("Saved successfully")
        compose.mainClock.autoAdvance = false
        compose.setContent {
            GlobalToast(message = message.value)
        }
        compose.mainClock.advanceTimeByFrame()
        compose.onNodeWithText("Saved successfully").assertIsDisplayed()

        // Clearing message begins exit animation; text must stay visible (not blank out) mid-exit.
        compose.runOnIdle { message.value = null }
        compose.mainClock.advanceTimeBy(50L)
        compose.onNodeWithText("Saved successfully").assertExists()
    }
}
