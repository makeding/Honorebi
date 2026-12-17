package com.beeregg2001.komorebi.data.repository.jellyfin

import com.beeregg2001.komorebi.data.model.Channel
import com.beeregg2001.komorebi.data.model.ChannelApiResponse
import com.beeregg2001.komorebi.data.model.ChannelCapabilities
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class JellyfinChannelMergePolicyTest {

    private fun sampleChannel(
        id: String,
        name: String,
        number: String,
        type: String = "IPTV",
        source: String = "Jellyfin",
    ): Channel = Channel(
        id = id,
        displayChannelId = id,
        name = name,
        channelNumber = number,
        type = type,
        isWatchable = true,
        isDisplay = true,
        programPresent = null,
        programFollowing = null,
        source = source,
        capabilities = ChannelCapabilities(liveStream = true, liveStreamSession = true),
    )

    @Test
    fun merge_prefersDirectJellyfinOverHonomiProxyAndDedupsByIdAndFallbackKey() {
        val grChannel = sampleChannel(id = "gr011", name = "NHK総合", number = "011", type = "GR", source = "Broadcast")
        val honomiProxied1 = sampleChannel(id = "jellyfin-ch1", name = "CCTV-1 (Proxy)", number = "1")
        val honomiProxied2 = sampleChannel(id = "proxy-custom-2", name = "CCTV-2", number = "2")
        val honomiOnly = sampleChannel(id = "jellyfin-ch3", name = "CCTV-3", number = "3")

        val direct1 = sampleChannel(id = "jellyfin-ch1", name = "CCTV-1 (Direct)", number = "1")
        val direct2 = sampleChannel(id = "jellyfin-ch2", name = "cctv-2", number = "2")

        val honomiResponse = ChannelApiResponse(
            terrestrial = listOf(grChannel),
            iptv = listOf(honomiProxied1, honomiProxied2, honomiOnly),
        )

        val merged = JellyfinChannelMergePolicy.merge(
            honomiResponse = honomiResponse,
            directJellyfinResult = Result.success(listOf(direct1, direct2)),
        )

        assertEquals(listOf(grChannel), merged.response.terrestrial)
        val iptv = merged.response.iptv.orEmpty()
        assertEquals(listOf("jellyfin-ch1", "jellyfin-ch2", "jellyfin-ch3"), iptv.map { it.id })
        assertEquals("CCTV-1 (Direct)", iptv[0].name)

        assertEquals(JellyfinChannelOwnership.DIRECT_JELLYFIN, merged.ownershipByChannelId["jellyfin-ch1"])
        assertEquals(JellyfinChannelOwnership.DIRECT_JELLYFIN, merged.ownershipByChannelId["jellyfin-ch2"])
        assertEquals(JellyfinChannelOwnership.HONOMITV_PROXY, merged.ownershipByChannelId["jellyfin-ch3"])
    }

    @Test
    fun merge_keepsHonomiChannelsAndSurfacesPartialIptvErrorWhenDirectFails() {
        val grChannel = sampleChannel(id = "gr011", name = "NHK総合", number = "011", type = "GR", source = "Broadcast")
        val honomiProxied = sampleChannel(id = "jellyfin-ch1", name = "CCTV-1", number = "1")
        val honomiResponse = ChannelApiResponse(
            terrestrial = listOf(grChannel),
            iptv = listOf(honomiProxied),
            sourceErrors = mapOf("BS" to null),
        )

        val merged = JellyfinChannelMergePolicy.merge(
            honomiResponse = honomiResponse,
            directJellyfinResult = Result.failure(IllegalStateException("Jellyfin unreachable")),
        )

        assertEquals(listOf(grChannel), merged.response.terrestrial)
        assertEquals(listOf(honomiProxied), merged.response.iptv)
        assertEquals(JellyfinChannelOwnership.HONOMITV_PROXY, merged.ownershipByChannelId["jellyfin-ch1"])
        assertEquals("Jellyfin unreachable", merged.response.sourceErrors["IPTV"])
        assertTrue(merged.response.sourceErrors.containsKey("BS"))
    }

    @Test
    fun merge_preservesHonomiChannelsWhenDirectIsNull() {
        val honomiProxied = sampleChannel(id = "jellyfin-ch1", name = "CCTV-1", number = "1")
        val honomiResponse = ChannelApiResponse(iptv = listOf(honomiProxied))

        val merged = JellyfinChannelMergePolicy.merge(
            honomiResponse = honomiResponse,
            directJellyfinResult = null,
        )

        assertEquals(listOf(honomiProxied), merged.response.iptv)
        assertEquals(JellyfinChannelOwnership.HONOMITV_PROXY, merged.ownershipByChannelId["jellyfin-ch1"])
        assertTrue(merged.response.sourceErrors.isEmpty())
    }
}
