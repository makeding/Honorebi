package com.beeregg2001.komorebi.ui.live

import com.beeregg2001.komorebi.data.model.Channel
import com.beeregg2001.komorebi.data.model.StreamQuality
import com.beeregg2001.komorebi.data.model.StreamSource
import com.beeregg2001.komorebi.media.playback.needsMpeg2Transcoding

/**
 * The channel data used by the live-player UI, derived from the currently selected
 * channel and the displayable channel list. Keeping this independent from Compose lets
 * every entry point (including mini-player selection) use the same navigation rules.
 */
internal data class LiveChannelNavigation(
    val flatChannels: List<Channel>,
    val currentChannel: Channel,
    val recentChannels: List<Channel>,
    val previousChannel: Channel?,
    val nextChannel: Channel?
)

internal fun deriveLiveChannelNavigation(
    selectedChannel: Channel,
    groupedChannels: Map<String, List<Channel>>,
    lastWatchedChannels: List<Channel>
): LiveChannelNavigation {
    val flatChannels = groupedChannels.values.flatten()
    val currentChannel = flatChannels.find { it.id == selectedChannel.id } ?: selectedChannel
    val channelsByUniqueId = flatChannels.associateBy(Channel::uniqueId)
    val recentChannels = lastWatchedChannels.mapNotNull { channelsByUniqueId[it.uniqueId] }
    val currentIndex = flatChannels.indexOfFirst { it.id == currentChannel.id }
    val canNavigate = flatChannels.size > 1 && currentIndex >= 0

    return LiveChannelNavigation(
        flatChannels = flatChannels,
        currentChannel = currentChannel,
        recentChannels = recentChannels,
        previousChannel = if (canNavigate) {
            flatChannels[(currentIndex - 1 + flatChannels.size) % flatChannels.size]
        } else {
            null
        },
        nextChannel = if (canNavigate) flatChannels[(currentIndex + 1) % flatChannels.size] else null
    )
}

internal fun effectiveLiveQualities(
    availableQualities: List<StreamQuality>,
    channel: Channel,
    currentRawMmtsQualities: List<StreamQuality> = emptyList(),
    source: StreamSource = StreamSource.KONOMITV,
): List<StreamQuality> =
    if (channel.supportsLiveStreamSession()) {
        listOf(StreamQuality("Direct", "direct"))
    } else if (source != StreamSource.EPGSTATION && channel.type.equals("BS4K", ignoreCase = true)) {
        currentRawMmtsQualities.ifEmpty { StreamQuality.rawMmtsQualities(channel) } +
            if (source == StreamSource.KONOMITV) availableQualities.filter { quality ->
                StreamQuality.DEFAULT_QUALITIES.any { it.value == quality.value }
            } else emptyList()
    } else {
        availableQualities
    }

internal fun initialLiveQuality(
    qualities: List<StreamQuality>, channel: Channel, source: StreamSource, preference: String,
): StreamQuality? {
    val saved = qualities.firstOrNull { it.value == preference }
    if (source == StreamSource.EPGSTATION && (saved == null || saved.isRawTs) && channel.needsMpeg2Transcoding()) {
        return qualities.firstOrNull { !it.isRawTs }
    }
    return saved
}

/** Resolve each slot from its own channel and the broadcast preference, never another slot. */
internal fun liveSlotQuality(
    availableQualities: List<StreamQuality>, channel: Channel, broadcastPreference: String,
    source: StreamSource = StreamSource.KONOMITV,
    preferRawMmts: Boolean = true,
): StreamQuality {
    val qualities = effectiveLiveQualities(availableQualities, channel, source = source)
    if (source != StreamSource.EPGSTATION && channel.type.equals("BS4K", ignoreCase = true)) {
        if (preferRawMmts) return qualities.first()
        val transcoded = qualities.filterNot { it.isRawMmts }
        return transcoded.firstOrNull { it.value == broadcastPreference }
            ?: transcoded.firstOrNull()
            ?: qualities.first()
    }
    return initialLiveQuality(qualities, channel, source, broadcastPreference)
        ?: qualities.firstOrNull()
        ?: StreamQuality.DEFAULT_QUALITIES.first()
}

internal fun isLiveMediaSessionLoading(
    currentChannelId: String,
    lastChannelIdForSwitchHint: String,
    hasRenderedFirstFrame: Boolean,
    isBuffering: Boolean
): Boolean =
    currentChannelId != lastChannelIdForSwitchHint || !hasRenderedFirstFrame || isBuffering

internal data class LiveLoadingPresentation(
    val isVisible: Boolean,
    val message: String
)

/** Pure loading decision for the main live playback surface. */
internal fun liveLoadingPresentation(
    streamSource: StreamSource,
    isEdcbDirect: Boolean,
    sseStatus: String,
    sseDetail: String,
    playerError: String?,
    isBuffering: Boolean,
    hasRenderedFirstFrame: Boolean,
    isPlaybackReady: Boolean,
    statusLoadingText: String,
    decodingText: String,
    waitingText: String,
): LiveLoadingPresentation {
    val isVisible = when {
        playerError != null -> false
        !hasRenderedFirstFrame || isBuffering -> true
        sseStatus == "Offline" && sseDetail.isNotEmpty() -> true
        streamSource == StreamSource.KONOMITV ->
            (sseStatus == "Standby" || sseStatus == "Offline") && sseDetail.isNotEmpty()
        streamSource == StreamSource.EDCB && !isEdcbDirect ->
            sseStatus == "Standby" || isBuffering
        else -> isBuffering
    }

    val message = when {
        !hasRenderedFirstFrame && isPlaybackReady -> decodingText
        !hasRenderedFirstFrame && sseDetail.isBlank() -> waitingText
        sseStatus == "Offline" && sseDetail.isNotEmpty() -> sseDetail
        streamSource == StreamSource.KONOMITV && sseStatus == "Standby" -> sseDetail.ifBlank { statusLoadingText }
        streamSource == StreamSource.EDCB && !isEdcbDirect && sseStatus == "Standby" -> sseDetail.ifBlank { statusLoadingText }
        else -> statusLoadingText
    }
    return LiveLoadingPresentation(isVisible = isVisible, message = message)
}
