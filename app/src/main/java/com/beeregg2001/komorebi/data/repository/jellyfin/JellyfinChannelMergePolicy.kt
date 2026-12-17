package com.beeregg2001.komorebi.data.repository.jellyfin

import com.beeregg2001.komorebi.data.model.Channel
import com.beeregg2001.komorebi.data.model.ChannelApiResponse

enum class JellyfinChannelOwnership {
    DIRECT_JELLYFIN,
    HONOMITV_PROXY,
}

data class MergedJellyfinChannelsResult(
    val response: ChannelApiResponse,
    val ownershipByChannelId: Map<String, JellyfinChannelOwnership>,
)

/**
 * Pure, deterministic merge and deduplication policy combining HonomiTV's ChannelApiResponse
 * with direct Jellyfin channels.
 */
object JellyfinChannelMergePolicy {
    private const val IPTV_SOURCE_KEY = "IPTV"

    fun merge(
        honomiResponse: ChannelApiResponse,
        directJellyfinResult: Result<List<Channel>>?,
    ): MergedJellyfinChannelsResult {
        val honomiIptv = honomiResponse.iptv.orEmpty()

        if (directJellyfinResult == null) {
            val ownership = honomiIptv.associate { it.id to JellyfinChannelOwnership.HONOMITV_PROXY }
            return MergedJellyfinChannelsResult(
                response = honomiResponse,
                ownershipByChannelId = ownership,
            )
        }

        if (directJellyfinResult.isFailure) {
            val error = directJellyfinResult.exceptionOrNull()?.message?.takeIf { it.isNotBlank() }
                ?: "Jellyfin からチャンネルを取得できませんでした。"
            val mergedErrors = honomiResponse.sourceErrors.toMutableMap()
            val existingIptvError = mergedErrors[IPTV_SOURCE_KEY]
            mergedErrors[IPTV_SOURCE_KEY] = if (existingIptvError.isNullOrBlank()) {
                error
            } else {
                "$existingIptvError / $error"
            }
            val ownership = honomiIptv.associate { it.id to JellyfinChannelOwnership.HONOMITV_PROXY }
            return MergedJellyfinChannelsResult(
                response = honomiResponse.copy(sourceErrors = mergedErrors),
                ownershipByChannelId = ownership,
            )
        }

        val directChannels = directJellyfinResult.getOrThrow()
        val ownership = linkedMapOf<String, JellyfinChannelOwnership>()
        val seenPrimaryKeys = mutableSetOf<String>()
        val seenSecondaryKeys = mutableSetOf<String>()
        val mergedIptv = mutableListOf<Channel>()

        for (channel in directChannels) {
            val primaryKey = normalizePrimaryKey(channel.id)
            if (!seenPrimaryKeys.add(primaryKey)) continue
            secondaryKey(channel)?.let(seenSecondaryKeys::add)
            mergedIptv.add(channel)
            ownership[channel.id] = JellyfinChannelOwnership.DIRECT_JELLYFIN
        }

        for (channel in honomiIptv) {
            val primaryKey = normalizePrimaryKey(channel.id)
            if (primaryKey in seenPrimaryKeys) continue
            val fallbackKey = secondaryKey(channel)
            if (fallbackKey != null && fallbackKey in seenSecondaryKeys) continue

            seenPrimaryKeys.add(primaryKey)
            if (fallbackKey != null) seenSecondaryKeys.add(fallbackKey)
            mergedIptv.add(channel)
            ownership[channel.id] = JellyfinChannelOwnership.HONOMITV_PROXY
        }

        return MergedJellyfinChannelsResult(
            response = honomiResponse.copy(iptv = mergedIptv),
            ownershipByChannelId = ownership,
        )
    }

    internal fun normalizePrimaryKey(channelId: String): String =
        channelId.trim().lowercase()

    internal fun secondaryKey(channel: Channel): String? {
        val isJellyfinOrIptv = channel.isJellyfin || channel.type.equals(IPTV_SOURCE_KEY, ignoreCase = true)
        if (!isJellyfinOrIptv) return null
        val number = channel.channelNumber.trim().lowercase()
        val name = channel.name.trim().lowercase()
        if (number.isEmpty() || number == "--" || name.isEmpty()) return null
        return "$number::$name"
    }
}
