package com.beeregg2001.komorebi.data.repository.jellyfin

import android.content.Context
import com.beeregg2001.komorebi.R
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinChannelDto
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinMediaStreamDto
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinProgramDto
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinVodItem
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinVodItemDto
import com.beeregg2001.komorebi.data.model.Channel
import com.beeregg2001.komorebi.data.model.ChannelCapabilities
import com.beeregg2001.komorebi.data.model.EpgGenre
import com.beeregg2001.komorebi.data.model.EpgProgram
import com.beeregg2001.komorebi.data.model.Genre
import com.beeregg2001.komorebi.data.model.Program
import okhttp3.HttpUrl
import java.time.Instant
import java.time.OffsetDateTime

internal class JellyfinDtoMapper(
    private val context: Context,
) {
    fun mapChannel(dto: JellyfinChannelDto, now: Instant): Channel? {
        val upstreamId = dto.id?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val prefixedId = "$JELLYFIN_ID_PREFIX$upstreamId"
        val current = dto.currentProgram?.let(::mapProgram)
        val validPresent = if (current != null && isProgramActiveAt(dto.currentProgram, upstreamId, now)) {
            current
        } else {
            null
        }

        return Channel(
            id = prefixedId,
            displayChannelId = prefixedId,
            name = dto.name?.takeIf { it.isNotBlank() } ?: context.getString(R.string.jellyfin_unnamed),
            channelNumber = dto.number?.takeIf { it.isNotBlank() }
                ?: dto.sortName?.takeIf { it.isNotBlank() }
                ?: "--",
            type = CHANNEL_TYPE_IPTV,
            isWatchable = true,
            is_subchannel = false,
            isDisplay = true,
            programPresent = validPresent,
            programFollowing = null,
            source = CHANNEL_SOURCE_JELLYFIN,
            capabilities = JELLYFIN_CAPABILITIES,
        )
    }

    fun isProgramActiveAt(
        dto: JellyfinProgramDto,
        expectedUpstreamChannelId: String,
        now: Instant,
    ): Boolean {
        val channelId = dto.channelId?.trim()
        if (channelId != null && channelId != expectedUpstreamChannelId) return false
        val start = parseInstant(dto.startDate) ?: return false
        val end = parseInstant(dto.endDate) ?: return false
        return !now.isBefore(start) && now.isBefore(end)
    }

    fun mapProgram(dto: JellyfinProgramDto): Program? {
        val programId = dto.id?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val startInstant = parseInstant(dto.startDate) ?: return null
        val endInstant = parseInstant(dto.endDate) ?: return null
        if (!endInstant.isAfter(startInstant)) return null

        val durationSeconds = ((endInstant.toEpochMilli() - startInstant.toEpochMilli()) / 1000L)
            .coerceIn(0L, Int.MAX_VALUE.toLong())
            .toInt()
        val genres = dto.genres.orEmpty()
            .filter { it.isNotBlank() }
            .map { Genre(major = it, middle = "") }

        return Program(
            id = "$JELLYFIN_ID_PREFIX$programId",
            title = dto.name?.takeIf { it.isNotBlank() } ?: context.getString(R.string.jellyfin_no_program_info),
            description = dto.overview.orEmpty(),
            detail = null,
            startTime = dto.startDate!!,
            endTime = dto.endDate!!,
            duration = durationSeconds,
            genres = genres,
            source = CHANNEL_SOURCE_JELLYFIN,
        )
    }

    fun mapEpgProgram(dto: JellyfinProgramDto): EpgProgram? {
        val programId = dto.id?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val channelId = dto.channelId?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val startInstant = parseInstant(dto.startDate) ?: return null
        val endInstant = parseInstant(dto.endDate) ?: return null
        if (!endInstant.isAfter(startInstant)) return null

        val durationSeconds = ((endInstant.toEpochMilli() - startInstant.toEpochMilli()) / 1000L)
            .coerceIn(0L, Int.MAX_VALUE.toLong())
            .toInt()
        val genres = dto.genres.orEmpty()
            .filter { it.isNotBlank() }
            .map { EpgGenre(major = it, middle = "") }

        val prefixedChannelId = "$JELLYFIN_ID_PREFIX$channelId"
        return EpgProgram(
            id = "$JELLYFIN_ID_PREFIX$programId",
            channel_id = prefixedChannelId,
            title = dto.name?.takeIf { it.isNotBlank() } ?: context.getString(R.string.jellyfin_no_program_info),
            description = dto.overview.orEmpty(),
            detail = null,
            start_time = dto.startDate!!,
            end_time = dto.endDate!!,
            duration = durationSeconds,
            is_free = true,
            genres = genres,
            video_type = null,
            audio_type = null,
            audio_sampling_rate = null,
            source = CHANNEL_SOURCE_JELLYFIN,
        )
    }

    fun mapVodItem(dto: JellyfinVodItemDto): JellyfinVodItem? {
        val id = dto.id?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val type = dto.type?.trim()?.takeIf { it.isNotEmpty() } ?: JellyfinVodItem.TYPE_VIDEO
        val firstMediaSource = dto.mediaSources?.firstOrNull()
        val runTimeTicks = dto.runTimeTicks ?: firstMediaSource?.runTimeTicks
        val audioStreams = firstMediaSource?.mediaStreams
            .orEmpty()
            .filter { it.type.equals("Audio", ignoreCase = true) }
        val primaryAudioStream = audioStreams.firstOrNull { it.isDefault == true } ?: audioStreams.firstOrNull()
        val primaryImageTag = dto.imageTags?.get("Primary")?.trim()?.takeIf { it.isNotEmpty() }
        val hasOwnLogo = !dto.imageTags?.get("Logo").isNullOrBlank()
        val hasParentLogo = !dto.parentLogoImageTag.isNullOrBlank()
        val hasOwnBanner = !dto.imageTags?.get("Banner").isNullOrBlank()
        val hasOwnBackdrop = dto.backdropImageTags?.any { it.isNotBlank() } == true
        val resolvedLogoItemId = when {
            hasOwnLogo -> id
            hasParentLogo -> dto.parentLogoItemId?.takeIf { it.isNotBlank() }
                ?: dto.seriesId?.takeIf { it.isNotBlank() }
            else -> dto.seriesId?.takeIf { it.isNotBlank() }
        }
        return JellyfinVodItem(
            id = id,
            name = dto.name?.takeIf { it.isNotBlank() } ?: context.getString(R.string.jellyfin_unnamed),
            type = type,
            overview = dto.overview.orEmpty(),
            primaryImageAspectRatio = dto.primaryImageAspectRatio,
            hasPrimaryImage = primaryImageTag != null,
            hasBackdropImage = hasOwnBackdrop,
            hasLogoImage = hasOwnLogo || hasParentLogo,
            hasBannerImage = hasOwnBanner,
            logoItemId = resolvedLogoItemId,
            runTimeTicks = runTimeTicks,
            playbackPositionTicks = (dto.userData?.playbackPositionTicks ?: 0L).coerceAtLeast(0L),
            playedPercentage = dto.userData?.playedPercentage,
            played = dto.userData?.played == true,
            lastPlayedDate = dto.userData?.lastPlayedDate?.trim()?.takeIf { it.isNotEmpty() },
            seriesId = dto.seriesId?.takeIf { it.isNotBlank() },
            seriesName = dto.seriesName?.takeIf { it.isNotBlank() },
            seasonId = dto.seasonId?.takeIf { it.isNotBlank() },
            seasonName = dto.seasonName?.takeIf { it.isNotBlank() },
            indexNumber = dto.indexNumber,
            parentIndexNumber = dto.parentIndexNumber,
            productionYear = dto.productionYear,
            communityRating = dto.communityRating,
            unplayedItemCount = dto.userData?.unplayedItemCount,
            path = dto.path?.takeIf { it.isNotBlank() }
                ?: firstMediaSource?.path?.takeIf { it.isNotBlank() },
            artists = dto.artists.orEmpty().mapNotNull { it.trim().takeIf(String::isNotEmpty) },
            albumArtist = dto.albumArtist?.trim()?.takeIf { it.isNotEmpty() },
            albumId = dto.albumId?.trim()?.takeIf { it.isNotEmpty() },
            albumName = dto.album?.trim()?.takeIf { it.isNotEmpty() },
            isFavorite = dto.userData?.isFavorite == true,
            primaryImageTag = primaryImageTag,
            albumPrimaryImageTag = dto.albumPrimaryImageTag?.trim()?.takeIf { it.isNotEmpty() },
            audioCodec = primaryAudioStream?.codec?.trim()?.takeIf { it.isNotEmpty() },
            bitDepth = primaryAudioStream?.bitDepth,
            sampleRate = primaryAudioStream?.sampleRate,
            channels = primaryAudioStream?.channels,
            audioBitrate = primaryAudioStream?.bitRate ?: firstMediaSource?.bitrate?.toInt(),
            childCount = dto.childCount,
            hasLyrics = dto.hasLyrics == true,
        )
    }

    fun resolveSubtitleStreamUrl(
        baseUrl: HttpUrl,
        itemId: String,
        mediaSourceId: String,
        stream: JellyfinMediaStreamDto,
    ): String? {
        val deliveryUrl = stream.deliveryUrl?.takeIf { it.isNotBlank() }
        if (deliveryUrl != null) {
            return baseUrl.resolve(deliveryUrl)?.toString()
        }
        val codecLower = stream.codec?.lowercase().orEmpty()
        val isExternalOrText = stream.isExternal == true ||
            stream.deliveryMethod.equals("External", ignoreCase = true) ||
            codecLower in EXTERNAL_SUBTITLE_CODECS
        if (!isExternalOrText) return null
        val index = stream.index ?: return null
        val extension = when (codecLower) {
            "ass", "ssa" -> "ass"
            "srt", "subrip" -> "srt"
            else -> "vtt"
        }
        return baseUrl.resolve("/Videos/$itemId/$mediaSourceId/Subtitles/$index/Stream.$extension")?.toString()
    }

    fun parseInstant(raw: String?): Instant? {
        if (raw.isNullOrBlank()) return null
        return runCatching { OffsetDateTime.parse(raw).toInstant() }.getOrNull()
    }

    companion object {
        const val JELLYFIN_ID_PREFIX = "jellyfin-"
        const val CHANNEL_TYPE_IPTV = "IPTV"
        const val CHANNEL_SOURCE_JELLYFIN = "Jellyfin"
        const val VOD_ITEM_FIELDS =
            "Overview,PrimaryImageAspectRatio,MediaSources,Path,RunTimeTicks,UserData,SeriesName,SeasonName,IndexNumber,ParentIndexNumber,Artists,AlbumArtist,AlbumId,Album,ProductionYear,CommunityRating,ChildCount"
        private val EXTERNAL_SUBTITLE_CODECS = setOf("vtt", "webvtt", "srt", "subrip", "ass", "ssa")
        private val CCTV_PATTERN = Regex("""^CCTV-(\d+)(\+)?""")
        val JELLYFIN_CAPABILITIES = ChannelCapabilities(
            liveStream = true,
            liveStreamSession = true,
            dataBroadcasting = false,
            recording = false,
            remotePlayback = true,
        )

        fun stripChannelPrefix(channelId: String): String =
            channelId.trim().removePrefix(JELLYFIN_ID_PREFIX)

        /**
         * Sorts CCTV-N(+) channels numerically while keeping all other channels in their original positions.
         */
        fun sortChannels(channels: List<JellyfinChannelDto>): List<JellyfinChannelDto> {
            val cctvPositions = mutableListOf<Int>()
            val cctvChannels = mutableListOf<JellyfinChannelDto>()
            channels.forEachIndexed { index, channel ->
                val name = channel.name
                if (name != null && CCTV_PATTERN.containsMatchIn(name)) {
                    cctvPositions.add(index)
                    cctvChannels.add(channel)
                }
            }
            val sortedCctv = cctvChannels.sortedWith(
                compareBy(
                    { CCTV_PATTERN.find(it.name.orEmpty())?.groupValues?.get(1)?.toIntOrNull() ?: Int.MAX_VALUE },
                    { if (CCTV_PATTERN.find(it.name.orEmpty())?.groupValues?.get(2) == "+") 1 else 0 },
                ),
            )
            val result = channels.toMutableList()
            cctvPositions.forEachIndexed { idx, position ->
                result[position] = sortedCctv[idx]
            }
            return result
        }
    }
}
