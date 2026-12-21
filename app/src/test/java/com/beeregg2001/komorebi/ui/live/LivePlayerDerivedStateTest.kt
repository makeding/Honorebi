package com.beeregg2001.komorebi.ui.live

import com.beeregg2001.komorebi.data.model.Channel
import com.beeregg2001.komorebi.data.model.StreamQuality
import com.beeregg2001.komorebi.data.model.StreamSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

@org.junit.runner.RunWith(org.robolectric.RobolectricTestRunner::class)
class LivePlayerDerivedStateTest {
    private val context: android.content.Context get() = org.robolectric.RuntimeEnvironment.getApplication()
    @Test
    fun iptvChannelTitleOmitsNumberPlaceholderAndSpacing() {
        val iptv = channel(id = "CCTV", type = "IPTV").copy(channelNumber = "--")
        assertNull(com.beeregg2001.komorebi.ui.player.liveChannelNumberLabel(context, iptv))
        assertEquals("CCTV", com.beeregg2001.komorebi.ui.player.liveChannelTitle(context, iptv))
        assertEquals("地デジ1  1", com.beeregg2001.komorebi.ui.player.liveChannelTitle(context, channel(id = "1")))
    }

    @Test
    fun slotQualitiesRemainIndependentAcrossIptvBroadcastAndBs4k() {
        val qualities = listOf(StreamQuality("Full HD", "1080p"), StreamQuality("HD", "720p"))
        val iptv = channel(type = "IPTV").copy(
            capabilities = com.beeregg2001.komorebi.data.model.ChannelCapabilities(liveStreamSession = true)
        )
        val broadcast = channel()
        for ((left, right) in listOf(iptv to broadcast, broadcast to iptv, iptv to iptv,
            broadcast to broadcast, iptv to channel(type = "BS4K"))) {
            val leftQuality = liveSlotQuality(qualities, left, "720p")
            val rightQuality = liveSlotQuality(qualities, right, "720p")
            for ((channel, quality) in listOf(left to leftQuality, right to rightQuality)) {
                when {
                    channel.supportsLiveStreamSession() -> assertEquals("direct", quality.value)
                    channel.type == "BS4K" -> assertTrue(quality.isRawMmts)
                    else -> assertEquals("720p", quality.value)
                }
            }
        }
    }

    @Test
    fun navigationUsesDisplayChannelInstancesAndWrapsAtBothEnds() {
        val first = channel(id = "1", networkId = 1, serviceId = 1)
        val second = channel(id = "2", networkId = 1, serviceId = 2)
        val staleSecond = channel(id = "2", networkId = 1, serviceId = 2)

        val navigation = deriveLiveChannelNavigation(
            selectedChannel = staleSecond,
            groupedChannels = linkedMapOf("GR" to listOf(first, second)),
            lastWatchedChannels = listOf(staleSecond)
        )

        assertSame(second, navigation.currentChannel)
        assertEquals(listOf(second), navigation.recentChannels)
        assertSame(first, navigation.previousChannel)
        assertSame(first, navigation.nextChannel)
    }

    @Test
    fun navigationDoesNotOfferPreviousOrNextForOneOrUnknownChannel() {
        val only = channel(id = "1")

        assertNull(
            deriveLiveChannelNavigation(only, mapOf("GR" to listOf(only)), emptyList()).previousChannel
        )
        assertNull(
            deriveLiveChannelNavigation(channel(id = "missing"), emptyMap(), emptyList()).nextChannel
        )
    }

    @Test
    fun bs4kCombinesRawLayersAndKonomiEncodingQualities() {
        val backendQualities = listOf(StreamQuality("HD", "hd"))
        val currentMptQualities = listOf(
            StreamQuality("自動", StreamQuality.RAW_MMTS_PRIMARY_VALUE, isRawMmts = true),
            StreamQuality("降雨放送", StreamQuality.RAW_MMTS_SECONDARY_VALUE,
                isRawMmts = true, videoPacketId = 0xe201)
        )

        assertEquals(backendQualities, effectiveLiveQualities(backendQualities, channel(type = "GR")))
        assertEquals(listOf(StreamQuality.RAW_MMTS_PRIMARY_VALUE),
            effectiveLiveQualities(backendQualities, channel(type = "BS4K")).map { it.value })
        assertEquals(currentMptQualities,
            effectiveLiveQualities(backendQualities, channel(type = "BS4K"), currentMptQualities))
        val expected = currentMptQualities.map { it.value } + StreamQuality.DEFAULT_QUALITIES.map { it.value }
        assertEquals(expected,
            effectiveLiveQualities(StreamQuality.DEFAULT_QUALITIES, channel(type = "BS4K"),
                currentMptQualities, StreamSource.KONOMITV).map { it.value })
        assertEquals(currentMptQualities,
            effectiveLiveQualities(StreamQuality.DEFAULT_QUALITIES, channel(type = "BS4K"),
                currentMptQualities, StreamSource.MIRAKURUN))
        assertTrue(liveSlotQuality(StreamQuality.DEFAULT_QUALITIES, channel(type = "BS4K"),
            "1080p", StreamSource.KONOMITV).isRawMmts)
    }

    @Test
    fun loadingPresentationPreservesSourceSpecificRulesAndMessages() {
        val konomi = liveLoadingPresentation(
            streamSource = StreamSource.KONOMITV,
            isEdcbDirect = false,
            sseStatus = "Offline",
            sseDetail = "再接続中",
            playerError = null,
            isBuffering = false,
            hasRenderedFirstFrame = true,
            isPlaybackReady = false,
            statusLoadingText = "読み込み中", decodingText = "映像をデコード中...", waitingText = "映像データを待っています..."
        )
        assertTrue(konomi.isVisible)
        assertEquals("再接続中", konomi.message)

        val offlineDirect = liveLoadingPresentation(
            streamSource = StreamSource.EDCB,
            isEdcbDirect = true,
            sseStatus = "Offline",
            sseDetail = "ネットワーク接続を確認しています…",
            playerError = null,
            isBuffering = false,
            hasRenderedFirstFrame = true,
            isPlaybackReady = false,
            statusLoadingText = "読み込み中", decodingText = "映像をデコード中...", waitingText = "映像データを待っています..."
        )
        assertTrue(offlineDirect.isVisible)
        assertEquals("ネットワーク接続を確認しています…", offlineDirect.message)

        val directEdcb = liveLoadingPresentation(
            streamSource = StreamSource.EDCB,
            isEdcbDirect = true,
            sseStatus = "Standby",
            sseDetail = "待機中",
            playerError = null,
            isBuffering = false,
            hasRenderedFirstFrame = true,
            isPlaybackReady = false,
            statusLoadingText = "読み込み中", decodingText = "映像をデコード中...", waitingText = "映像データを待っています..."
        )
        assertFalse(directEdcb.isVisible)

        val decoding = liveLoadingPresentation(
            streamSource = StreamSource.MIRAKURUN,
            isEdcbDirect = false,
            sseStatus = "Standby",
            sseDetail = "",
            playerError = null,
            isBuffering = false,
            hasRenderedFirstFrame = false,
            isPlaybackReady = true,
            statusLoadingText = "読み込み中", decodingText = "映像をデコード中...", waitingText = "映像データを待っています..."
        )
        assertTrue(decoding.isVisible)
        assertEquals("映像をデコード中...", decoding.message)
    }

    @Test
    fun bufferingAfterFirstFrameIsVisibleEvenWhenKonomiServerIsOnAir() {
        fun presentation(source: StreamSource, buffering: Boolean, detail: String = "ライブストリームは ONAir です", error: String? = null) =
            liveLoadingPresentation(source, false, "ONAir", detail, error, buffering,
                hasRenderedFirstFrame = true, isPlaybackReady = !buffering, statusLoadingText = "読み込み中", decodingText = "映像をデコード中...", waitingText = "映像データを待っています...")
        for (source in StreamSource.entries) {
            assertTrue(presentation(source, true).isVisible)
            assertEquals("読み込み中", presentation(source, true).message)
            assertFalse(presentation(source, false).isVisible)
            assertFalse(presentation(source, true, error = "E-01M").isVisible)
        }
        val standby = liveLoadingPresentation(StreamSource.EDCB, false, "Standby", "", null,
            false, true, false, "読み込み中", "映像をデコード中...", "映像データを待っています...")
        assertTrue(standby.isVisible)
        assertEquals("読み込み中", standby.message)
    }

    @Test
    fun mediaSessionLoadingIncludesSwitchFirstFrameAndBuffering() {
        assertTrue(isLiveMediaSessionLoading("new", "old", true, false))
        assertTrue(isLiveMediaSessionLoading("same", "same", false, false))
        assertTrue(isLiveMediaSessionLoading("same", "same", true, true))
        assertFalse(isLiveMediaSessionLoading("same", "same", true, false))
    }

    private fun channel(
        id: String = "channel",
        networkId: Long = 1L,
        serviceId: Long = 1L,
        type: String = "GR"
    ) = Channel(
        id = id,
        displayChannelId = id,
        name = id,
        channelNumber = id,
        networkId = networkId,
        serviceId = serviceId,
        type = type,
        isWatchable = true,
        isDisplay = true,
        programPresent = null,
        programFollowing = null,
        remocon_Id = 1
    )
}
