package com.beeregg2001.komorebi.data.api.epgstation

import com.beeregg2001.komorebi.data.api.edcb.EdcbConstants
import com.beeregg2001.komorebi.data.model.Channel
import com.beeregg2001.komorebi.data.model.ChannelApiResponse
import com.beeregg2001.komorebi.data.model.ChannelCapabilities
import com.beeregg2001.komorebi.data.model.EpgChannel
import com.beeregg2001.komorebi.data.model.EpgChannelWrapper
import com.beeregg2001.komorebi.data.model.EpgGenre
import com.beeregg2001.komorebi.data.model.EpgProgram
import com.beeregg2001.komorebi.data.model.Genre
import com.beeregg2001.komorebi.data.model.Program
import com.beeregg2001.komorebi.data.model.ProgramSearchCondition
import com.beeregg2001.komorebi.data.model.ProgramSearchConditionDate
import com.beeregg2001.komorebi.data.model.ProgramSearchConditionService
import com.beeregg2001.komorebi.data.model.RecordSettings
import com.beeregg2001.komorebi.data.model.RecordedChannel
import com.beeregg2001.komorebi.data.model.RecordedProgram
import com.beeregg2001.komorebi.data.model.RecordedVideo
import com.beeregg2001.komorebi.data.model.RecordingFolder
import com.beeregg2001.komorebi.data.model.ReservationCondition
import com.beeregg2001.komorebi.data.model.ReservationConditionAddRequest
import com.beeregg2001.komorebi.data.model.ReservationConditionUpdateRequest
import com.beeregg2001.komorebi.data.model.ReserveChannel
import com.beeregg2001.komorebi.data.model.ReserveGenre
import com.beeregg2001.komorebi.data.model.ReserveItem
import com.beeregg2001.komorebi.data.model.ReserveProgramDetail
import com.beeregg2001.komorebi.data.model.ReserveRecordSettings
import com.beeregg2001.komorebi.data.model.ReserveRequest
import com.google.gson.annotations.SerializedName
import java.time.Instant
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

data class EpgStationChannel(
    val id: Long,
    val serviceId: Long,
    val networkId: Long,
    val name: String,
    val halfWidthName: String = "",
    val hasLogoData: Boolean = false,
    val channelType: String = "GR",
    val channel: String? = null,
    val remoteControlKeyId: Int? = null,
)

data class EpgStationSchedule(
    val channel: EpgStationChannel,
    val programs: List<EpgStationProgram> = emptyList(),
)

data class EpgStationProgram(
    val id: Long,
    val channelId: Long,
    val startAt: Long,
    val endAt: Long,
    val isFree: Boolean = true,
    val name: String = "",
    val description: String? = null,
    val extended: String? = null,
    val genre1: Int? = null,
    val subGenre1: Int? = null,
    val genre2: Int? = null,
    val subGenre2: Int? = null,
    val genre3: Int? = null,
    val subGenre3: Int? = null,
    val videoType: String? = null,
    val videoResolution: String? = null,
    val videoStreamContent: Int? = null,
    val videoComponentType: Int? = null,
    val audioSamplingRate: Int? = null,
    val audioComponentType: Int? = null,
)

data class EpgStationRecordedResponse(
    val records: List<EpgStationRecordedItem> = emptyList(),
    val total: Int = 0,
)

data class EpgStationRecordedItem(
    val id: Int,
    val ruleId: Int? = null,
    val programId: Long? = null,
    val channelId: Long? = null,
    val startAt: Long,
    val endAt: Long,
    val name: String = "",
    val description: String? = null,
    val extended: String? = null,
    val genre1: Int? = null,
    val subGenre1: Int? = null,
    val genre2: Int? = null,
    val subGenre2: Int? = null,
    val genre3: Int? = null,
    val subGenre3: Int? = null,
    val videoType: String? = null,
    val videoResolution: String? = null,
    val audioSamplingRate: Int? = null,
    val isRecording: Boolean = false,
    val isEncoding: Boolean = false,
    val isProtected: Boolean = false,
    val thumbnails: List<Int>? = null,
    val videoFiles: List<EpgStationVideoFile>? = null,
    @SerializedName("dropLogFile") val dropLog: EpgStationDropLog? = null,
)

data class EpgStationVideoFile(
    val id: Int,
    val name: String = "",
    val filename: String = "",
    val type: String = "ts",
    val size: Long = 0L,
)

data class EpgStationDropLog(
    val id: Int = 0,
    val dropCnt: Long = 0L,
    val errorCnt: Long = 0L,
    val scramblingCnt: Long = 0L,
)

data class EpgStationReservesResponse(
    val reserves: List<EpgStationReserveItem> = emptyList(),
    val total: Int = 0,
)

data class EpgStationReserveItem(
    val id: Int,
    val ruleId: Int? = null,
    val isSkip: Boolean = false,
    val isOverlap: Boolean = false,
    val isConflict: Boolean = false,
    val isTimeSpecified: Boolean = false,
    val programId: Long? = null,
    val channelId: Long,
    val startAt: Long,
    val endAt: Long,
    val name: String = "",
    val description: String? = null,
    val extended: String? = null,
    val genre1: Int? = null,
    val subGenre1: Int? = null,
    val genre2: Int? = null,
    val subGenre2: Int? = null,
    val genre3: Int? = null,
    val subGenre3: Int? = null,
    val isFree: Boolean = true,
    val videoType: String? = null,
    val audioSamplingRate: Int? = null,
    val allowEndLack: Boolean = true,
    val parentDirectoryName: String? = null,
    val directory: String? = null,
    val recordedFormat: String? = null,
    val encodeMode1: String? = null,
)

data class EpgStationAddReserveRequest(
    val programId: Long? = null,
    val allowEndLack: Boolean = true,
    val removeDataBroadcast: Boolean = false,
    val option: EpgStationReserveOption? = null,
    val saveOption: EpgStationReserveSaveOption? = null,
    val encodeOption: EpgStationReserveEncodeOption? = null,
)

data class EpgStationUpdateReserveRequest(
    val allowEndLack: Boolean = true,
    val removeDataBroadcast: Boolean = false,
    val option: EpgStationReserveOption? = null,
    val saveOption: EpgStationReserveSaveOption? = null,
    val encodeOption: EpgStationReserveEncodeOption? = null,
)

data class EpgStationReserveOption(
    val enable: Boolean = true,
    val allowEndLack: Boolean = true,
    val avoidDuplicate: Boolean = false,
)

data class EpgStationReserveSaveOption(
    val parentDirectoryName: String? = null,
    val directory: String? = null,
)

data class EpgStationReserveEncodeOption(
    val mode1: String? = null,
    val isDeleteOriginalAfterEncode: Boolean = false,
)

data class EpgStationAddReserveResponse(
    val reserveId: Int,
)

data class EpgStationRulesResponse(
    val rules: List<EpgStationRule> = emptyList(),
    val total: Int = 0,
)

data class EpgStationRule(
    val id: Int,
    val isTimeSpecification: Boolean = false,
    val searchOption: EpgStationRuleSearchOption = EpgStationRuleSearchOption(),
    val reserveOption: EpgStationRuleReserveOption = EpgStationRuleReserveOption(),
    val saveOption: EpgStationReserveSaveOption? = null,
    val encodeOption: EpgStationReserveEncodeOption? = null,
    val reservesCnt: Int? = null,
)

data class EpgStationRuleAddRequest(
    val isTimeSpecification: Boolean = false,
    val searchOption: EpgStationRuleSearchOption,
    val reserveOption: EpgStationRuleReserveOption,
    val saveOption: EpgStationReserveSaveOption? = null,
    val encodeOption: EpgStationReserveEncodeOption? = null,
)

data class EpgStationRuleSearchOption(
    val keyword: String? = null,
    val ignoreKeyword: String? = null,
    val keyCS: Boolean? = null,
    val keyRegExp: Boolean? = null,
    val name: Boolean? = null,
    val description: Boolean? = null,
    val extended: Boolean? = null,
    val ignoreKeyCS: Boolean? = null,
    val ignoreKeyRegExp: Boolean? = null,
    val ignoreName: Boolean? = null,
    val ignoreDescription: Boolean? = null,
    val ignoreExtended: Boolean? = null,
    @SerializedName("GR") val gr: Boolean? = null,
    @SerializedName("BS") val bs: Boolean? = null,
    @SerializedName("CS") val cs: Boolean? = null,
    @SerializedName("SKY") val sky: Boolean? = null,
    val channelIds: List<Long>? = null,
    val genres: List<EpgStationRuleGenre>? = null,
    val times: List<EpgStationRuleTime>? = null,
    val isFree: Boolean? = null,
    val durationMin: Int? = null,
    val durationMax: Int? = null,
    val avoidDuplicate: Boolean? = null,
    val periodToAvoidDuplicate: Int? = null,
)

data class EpgStationRuleGenre(
    val genre: Int,
    val subGenre: Int? = null,
)

data class EpgStationRuleTime(
    val start: Int? = null,
    val range: Int? = null,
    val week: Int,
)

data class EpgStationRuleReserveOption(
    val enable: Boolean = true,
    val allowEndLack: Boolean = true,
    val avoidDuplicate: Boolean = false,
    val periodToAvoidDuplicate: Int? = null,
)

data class EpgStationAddRuleResponse(
    val ruleId: Int,
)

data class EpgStationConfig(
    val streamConfig: EpgStationStreamConfig? = null,
)

data class EpgStationStreamConfig(
    val live: EpgStationLiveStreamConfig? = null,
    val recorded: EpgStationRecordedStreamConfig? = null,
)

data class EpgStationLiveStreamConfig(
    val ts: EpgStationLiveTsConfig? = null,
)

data class EpgStationLiveTsConfig(
    val m2ts: List<EpgStationStreamModeItem>? = null,
)

data class EpgStationRecordedStreamConfig(
    val ts: EpgStationRecordedTsConfig? = null,
)

data class EpgStationRecordedTsConfig(
    val hls: List<String>? = null,
)

data class EpgStationStreamModeItem(
    val name: String = "",
    val isUnconverted: Boolean = false,
)

/**
 * Pure DTO <-> Domain mapping helpers for EPGStation v2 API.
 */
object EpgStationDataMapper {

    private val JST_ZONE: ZoneId = ZoneId.of("Asia/Tokyo")

    fun formatEpochMsToIso(epochMs: Long): String {
        if (epochMs <= 0L) return ""
        return Instant.ofEpochMilli(epochMs)
            .atZone(JST_ZONE)
            .format(DateTimeFormatter.ISO_OFFSET_DATE_TIME)
    }

    fun parseIsoToEpochMs(iso: String?): Long? {
        if (iso.isNullOrBlank()) return null
        return runCatching { OffsetDateTime.parse(iso).toInstant().toEpochMilli() }.getOrNull()
    }

    fun mapGenres(
        genre1: Int?,
        subGenre1: Int?,
        genre2: Int?,
        subGenre2: Int?,
        genre3: Int?,
        subGenre3: Int?,
    ): List<EpgGenre> {
        val pairs = listOf(
            genre1 to subGenre1,
            genre2 to subGenre2,
            genre3 to subGenre3,
        )
        return pairs.mapNotNull { (g, sub) -> mapSingleGenre(g, sub) }
    }

    fun mapSingleGenre(genre: Int?, subGenre: Int?): EpgGenre? {
        if (genre == null) return null
        val tuple = EdcbConstants.CONTENT_TYPE[genre] ?: return null
        val major = tuple.first
        val middle = subGenre?.let { tuple.second[it] } ?: "その他"
        return EpgGenre(major = major, middle = middle)
    }

    fun resolveMajorGenreCode(majorName: String?): Int? {
        if (majorName.isNullOrBlank()) return null
        return EdcbConstants.CONTENT_TYPE.entries
            .firstOrNull { it.value.first == majorName }
            ?.key
    }

    fun resolveRuleGenre(genre: Genre): EpgStationRuleGenre? {
        val majorEntry = EdcbConstants.CONTENT_TYPE.entries
            .firstOrNull { it.value.first == genre.major }
            ?: return null
        val subCode = majorEntry.value.second.entries
            .firstOrNull { it.value == genre.middle }
            ?.key
        return EpgStationRuleGenre(genre = majorEntry.key, subGenre = subCode)
    }

    private val EpgStationChannel.broadcastType: String
        get() = if (channelType == "GR-ALT") "GR" else channelType

    fun resolveChannelNumber(channel: EpgStationChannel): String =
        channel.channel.orEmpty().ifBlank {
            channel.remoteControlKeyId?.toString() ?: channel.serviceId.toString()
        }

    fun toChannelApiResponse(
        channels: List<EpgStationChannel>,
        schedules: List<EpgStationSchedule>,
        nowMs: Long = System.currentTimeMillis(),
    ): ChannelApiResponse {
        val scheduleByChannelId = schedules.associateBy { it.channel.id }
        val mapped = channels.map { ch ->
            val programs = scheduleByChannelId[ch.id]?.programs
                .orEmpty()
                .sortedBy { it.startAt }
            val present = programs.firstOrNull { it.startAt <= nowMs && nowMs < it.endAt }
            val following = programs.firstOrNull {
                it.startAt >= (present?.endAt ?: nowMs)
            }
            Channel(
                id = ch.id.toString(),
                displayChannelId = ch.id.toString(),
                name = ch.name,
                channelNumber = resolveChannelNumber(ch),
                networkId = ch.networkId,
                serviceId = ch.serviceId,
                type = ch.broadcastType,
                isWatchable = true,
                isDisplay = present != null,
                programPresent = present?.toDomainProgram(),
                programFollowing = following?.toDomainProgram(),
                remocon_Id = ch.remoteControlKeyId,
                capabilities = ChannelCapabilities(liveStream = true, recording = true),
            )
        }
        return ChannelApiResponse(
            terrestrial = mapped.filter { it.type == "GR" }.ifEmpty { null },
            bs = mapped.filter { it.type == "BS" }.ifEmpty { null },
            cs = mapped.filter { it.type == "CS" }.ifEmpty { null },
            sky = mapped.filter { it.type == "SKY" }.ifEmpty { null },
            bs4k = mapped.filter { it.type == "BS4K" }.ifEmpty { null },
            others = mapped.filter { it.type !in setOf("GR", "BS", "CS", "SKY", "BS4K") }.ifEmpty { null },
        )
    }

    fun EpgStationProgram.toDomainProgram(): Program {
        val durationSec = ((endAt - startAt) / 1000L).coerceAtLeast(0L).toInt()
        val detailMap = extended?.takeIf { it.isNotBlank() }?.let { mapOf("番組詳細" to it) }
        val mappedGenres = mapGenres(genre1, subGenre1, genre2, subGenre2, genre3, subGenre3)
            .map { Genre(major = it.major, middle = it.middle) }
            .ifEmpty { null }
        return Program(
            id = id.toString(),
            title = name,
            description = description.orEmpty(),
            detail = detailMap,
            startTime = formatEpochMsToIso(startAt),
            endTime = formatEpochMsToIso(endAt),
            duration = durationSec,
            genres = mappedGenres,
            videoResolution = videoResolution,
            videoCodec = videoType,
        )
    }

    fun toEpgChannelWrappers(
        schedules: List<EpgStationSchedule>,
        channelTypeFilter: String? = null,
    ): List<EpgChannelWrapper> {
        return schedules
            .filter { channelTypeFilter == null || it.channel.broadcastType.equals(channelTypeFilter, ignoreCase = true) }
            .map { schedule ->
                val ch = schedule.channel
                val channelIdStr = ch.id.toString()
                val epgChannel = EpgChannel(
                    id = channelIdStr,
                    display_channel_id = channelIdStr,
                    network_id = ch.networkId.toInt(),
                    service_id = ch.serviceId.toInt(),
                    remocon_id = ch.remoteControlKeyId,
                    channel_number = resolveChannelNumber(ch),
                    type = ch.broadcastType,
                    name = ch.name,
                    is_watchable = true,
                    capabilities = ChannelCapabilities(liveStream = true, recording = true),
                )
                val epgPrograms = schedule.programs
                    .sortedBy { it.startAt }
                    .map { p -> p.toEpgProgram(ch) }
                EpgChannelWrapper(channel = epgChannel, programs = epgPrograms)
            }
    }

    fun EpgStationProgram.toEpgProgram(channel: EpgStationChannel): EpgProgram {
        val durationSec = ((endAt - startAt) / 1000L).coerceAtLeast(0L).toInt()
        return EpgProgram(
            id = id.toString(),
            channel_id = channelId.toString(),
            network_id = channel.networkId.toInt(),
            service_id = channel.serviceId.toInt(),
            event_id = null,
            title = name,
            description = description.orEmpty(),
            extended = extended,
            detail = extended?.takeIf { it.isNotBlank() }?.let { mapOf("番組詳細" to it) },
            start_time = formatEpochMsToIso(startAt),
            end_time = formatEpochMsToIso(endAt),
            duration = durationSec,
            is_free = isFree,
            genres = mapGenres(genre1, subGenre1, genre2, subGenre2, genre3, subGenre3),
            video_type = videoType,
            audio_type = null,
            audio_sampling_rate = audioSamplingRate?.toString(),
        )
    }

    fun EpgStationRecordedItem.playbackFile(
        channelsById: Map<Long, EpgStationChannel>,
        preferOriginal: Boolean,
    ): EpgStationVideoFile? {
        val files = videoFiles.orEmpty()
        val original = files.firstOrNull { it.type == "ts" }
        val isBs4k = channelId?.let { channelsById[it]?.channelType } == "BS4K"
        if (original != null && (preferOriginal || isBs4k || original.isMmts)) return original
        return files.firstOrNull { it.type.equals("encoded", ignoreCase = true) } ?: files.firstOrNull()
    }

    private val EpgStationVideoFile.isMmts: Boolean
        get() = filename.endsWith(".mmts", ignoreCase = true) || filename.endsWith(".tlv", ignoreCase = true)

    fun EpgStationRecordedItem.toRecordedProgram(
        channelsById: Map<Long, EpgStationChannel>,
        baseUrl: String,
        preferOriginal: Boolean,
    ): RecordedProgram {
        val durationSec = ((endAt - startAt) / 1000.0).coerceAtLeast(0.0)
        val ch = channelId?.let { channelsById[it] }
        val recordedChannel = ch?.let {
            RecordedChannel(
                id = it.id.toString(),
                networkId = it.networkId.toInt(),
                serviceId = it.serviceId.toInt(),
                displayChannelId = it.id.toString(),
                type = it.broadcastType,
                name = it.name,
                channelNumber = resolveChannelNumber(it),
            )
        }
        val primaryFile = playbackFile(channelsById, preferOriginal)
        val container = when {
            primaryFile?.isMmts == true -> "MMT/TLV"
            primaryFile?.filename?.endsWith(".mp4", ignoreCase = true) == true -> "MP4"
            primaryFile?.filename?.endsWith(".webm", ignoreCase = true) == true -> "WebM"
            primaryFile?.type.equals("encoded", ignoreCase = true) -> "MP4"
            else -> "MPEG-TS"
        }
        val recordedVideo = RecordedVideo(
            id = primaryFile?.id ?: id,
            status = if (isRecording) "Recording" else "Recorded",
            filePath = primaryFile?.filename.orEmpty(),
            recordingStartTime = formatEpochMsToIso(startAt),
            recordingEndTime = formatEpochMsToIso(endAt),
            duration = durationSec,
            containerFormat = container,
            videoCodec = videoType ?: "mpeg2",
            audioCodec = "AAC",
        )
        val thumbUrl = thumbnails?.firstOrNull()?.let { thumbId ->
            if (baseUrl.isNotBlank()) "${baseUrl.trimEnd('/')}/api/thumbnails/$thumbId" else null
        }
        return RecordedProgram(
            id = id,
            title = name,
            description = description.orEmpty(),
            detail = extended?.takeIf { it.isNotBlank() }?.let { mapOf("番組詳細" to it) },
            startTime = formatEpochMsToIso(startAt),
            endTime = formatEpochMsToIso(endAt),
            duration = durationSec,
            isPartiallyRecorded = (dropLog?.dropCnt ?: 0L) > 0L,
            channel = recordedChannel,
            recordedVideo = recordedVideo,
            genres = mapGenres(genre1, subGenre1, genre2, subGenre2, genre3, subGenre3),
            isRecording = isRecording,
            apiThumbnailUrl = thumbUrl,
        )
    }

    fun EpgStationReserveItem.toReserveItem(
        channelsById: Map<Long, EpgStationChannel>,
        nowMs: Long = System.currentTimeMillis(),
    ): ReserveItem {
        val ch = channelsById[channelId]
        val reserveChannel = ReserveChannel(
            id = channelId.toString(),
            network_Id = ch?.networkId ?: 0L,
            service_Id = ch?.serviceId ?: 0L,
            channelNumber = ch?.let(::resolveChannelNumber) ?: channelId.toString(),
            displayChannelId = channelId.toString(),
            type = ch?.broadcastType ?: "GR",
            name = ch?.name ?: "不明なチャンネル",
        )
        val durationSec = ((endAt - startAt) / 1000L).coerceAtLeast(0L).toInt()
        val genres = mapGenres(genre1, subGenre1, genre2, subGenre2, genre3, subGenre3)
            .map { ReserveGenre(major = it.major, middle = it.middle) }
        val reserveProgram = ReserveProgramDetail(
            id = (programId ?: id.toLong()).toString(),
            title = name.ifBlank { "番組情報なし" },
            description = description.orEmpty(),
            startTime = formatEpochMsToIso(startAt),
            endTime = formatEpochMsToIso(endAt),
            duration = durationSec,
            genres = genres,
            detail = extended?.takeIf { it.isNotBlank() }?.let { mapOf("番組詳細" to it) },
            isFree = isFree,
            videoType = videoType,
            audioSamplingRate = audioSamplingRate?.toString(),
        )
        val availability = when {
            isConflict -> "Unavailable"
            isOverlap || isSkip -> "Partial"
            else -> "Full"
        }
        val isRecording = !isSkip && !isOverlap && !isConflict && nowMs in startAt..endAt
        val folders = listOfNotNull(
            listOfNotNull(parentDirectoryName, directory)
                .filter { it.isNotBlank() }
                .joinToString("/")
                .takeIf { it.isNotBlank() }
        )
        val recordSettings = ReserveRecordSettings(
            isEnabled = !isSkip,
            recordingFolders = folders,
        )
        return ReserveItem(
            id = id,
            channel = reserveChannel,
            program = reserveProgram,
            isRecordingInProgress = isRecording,
            recordingAvailability = availability,
            recordSettings = recordSettings,
        )
    }

    fun toAddReserveRequest(request: ReserveRequest): EpgStationAddReserveRequest {
        val parsedProgramId = request.programId.substringAfterLast('_').toLongOrNull()
            ?: throw IllegalArgumentException("無効な番組 ID です: ${request.programId}")
        val folderPath = request.recordSettings.recordingFolders?.firstOrNull()?.takeIf { it.isNotBlank() }
        return EpgStationAddReserveRequest(
            programId = parsedProgramId,
            allowEndLack = true,
            option = EpgStationReserveOption(
                enable = request.recordSettings.isEnabled,
                allowEndLack = true,
                avoidDuplicate = false,
            ),
            saveOption = folderPath?.let { EpgStationReserveSaveOption(directory = it) },
        )
    }

    fun toUpdateReserveRequest(request: ReserveRequest): EpgStationUpdateReserveRequest {
        val folderPath = request.recordSettings.recordingFolders?.firstOrNull()?.takeIf { it.isNotBlank() }
        return EpgStationUpdateReserveRequest(
            allowEndLack = true,
            option = EpgStationReserveOption(
                enable = request.recordSettings.isEnabled,
                allowEndLack = true,
                avoidDuplicate = false,
            ),
            saveOption = folderPath?.let { EpgStationReserveSaveOption(directory = it) },
        )
    }

    fun EpgStationRule.toReservationCondition(
        channelsById: Map<Long, EpgStationChannel>,
    ): ReservationCondition {
        val serviceRanges = searchOption.channelIds?.mapNotNull { chId ->
            channelsById[chId]?.let { ch ->
                ProgramSearchConditionService(
                    networkId = ch.networkId.toInt(),
                    transportStreamId = 0,
                    serviceId = ch.serviceId.toInt(),
                )
            }
        }
        val genreRanges = searchOption.genres?.mapNotNull { rg ->
            mapSingleGenre(rg.genre, rg.subGenre)?.let { Genre(major = it.major, middle = it.middle) }
        }
        val dateRanges = searchOption.times?.flatMap { time ->
            decodeWeekBitmask(time.week).map { dayOfWeek ->
                val startHour = time.start ?: 0
                val range = time.range ?: 24
                val totalEndHour = startHour + range
                val endDayOffset = totalEndHour / 24
                val endHour = totalEndHour % 24
                ProgramSearchConditionDate(
                    startDayOfWeek = dayOfWeek,
                    startHour = startHour,
                    startMinute = 0,
                    endDayOfWeek = (dayOfWeek + endDayOffset) % 7,
                    endHour = endHour,
                    endMinute = 0,
                )
            }
        }
        val isTitleOnly = (searchOption.name == true) &&
            (searchOption.description != true) &&
            (searchOption.extended != true)
        val broadcastType = when (searchOption.isFree) {
            true -> "FreeOnly"
            false -> "PaidOnly"
            null -> "All"
        }
        val dupScope = if (searchOption.avoidDuplicate == true || reserveOption.avoidDuplicate) {
            "AllChannels"
        } else {
            "None"
        }
        val periodDays = searchOption.periodToAvoidDuplicate
            ?: reserveOption.periodToAvoidDuplicate
            ?: 6

        val searchCondition = ProgramSearchCondition(
            isEnabled = reserveOption.enable,
            keyword = searchOption.keyword.orEmpty(),
            excludeKeyword = searchOption.ignoreKeyword.orEmpty(),
            isTitleOnly = isTitleOnly,
            isCaseSensitive = searchOption.keyCS ?: false,
            isRegexSearchEnabled = searchOption.keyRegExp ?: false,
            serviceRanges = serviceRanges,
            genreRanges = genreRanges,
            dateRanges = dateRanges,
            durationRangeMin = searchOption.durationMin?.let { it / 60 },
            durationRangeMax = searchOption.durationMax?.let { it / 60 },
            broadcastType = broadcastType,
            duplicateTitleCheckScope = dupScope,
            duplicateTitleCheckPeriodDays = periodDays,
        )

        val folders = listOfNotNull(saveOption?.directory?.takeIf { it.isNotBlank() }?.let {
            RecordingFolder(recordingFolderPath = it)
        })

        return ReservationCondition(
            id = id,
            reservationCount = reservesCnt ?: 0,
            programSearchCondition = searchCondition,
            recordSettings = RecordSettings(
                isEnabled = reserveOption.enable,
                recordingFolders = folders,
            ),
        )
    }

    fun toRuleAddRequest(
        request: ReservationConditionAddRequest,
        channels: List<EpgStationChannel>,
    ): EpgStationRuleAddRequest = buildRuleAddRequest(
        search = request.programSearchCondition,
        recordSettings = request.recordSettings,
        channels = channels,
    )

    fun toRuleUpdateRequest(
        request: ReservationConditionUpdateRequest,
        channels: List<EpgStationChannel>,
    ): EpgStationRuleAddRequest = buildRuleAddRequest(
        search = request.programSearchCondition,
        recordSettings = request.recordSettings,
        channels = channels,
    )

    private fun buildRuleAddRequest(
        search: ProgramSearchCondition,
        recordSettings: RecordSettings,
        channels: List<EpgStationChannel>,
    ): EpgStationRuleAddRequest {
        val channelIds = search.serviceRanges?.mapNotNull { sr ->
            channels.firstOrNull {
                it.networkId.toInt() == sr.networkId && it.serviceId.toInt() == sr.serviceId
            }?.id
        }?.takeIf { it.isNotEmpty() }

        val genres = search.genreRanges?.mapNotNull(::resolveRuleGenre)?.takeIf { it.isNotEmpty() }

        val times = search.dateRanges?.map { dr ->
            val rawHours = ((dr.endDayOfWeek - dr.startDayOfWeek + 7) % 7) * 24 +
                (dr.endHour - dr.startHour)
            val range = rawHours.coerceIn(1, 24)
            EpgStationRuleTime(
                start = dr.startHour.coerceIn(0, 23),
                range = range,
                week = 1 shl (dr.startDayOfWeek.coerceIn(0, 6)),
            )
        }?.takeIf { it.isNotEmpty() }

        val isFree = when (search.broadcastType) {
            "FreeOnly" -> true
            "PaidOnly" -> false
            else -> null
        }
        val avoidDup = search.duplicateTitleCheckScope != "None"
        val enabled = search.isEnabled && recordSettings.isEnabled

        return EpgStationRuleAddRequest(
            isTimeSpecification = false,
            searchOption = EpgStationRuleSearchOption(
                keyword = search.keyword.takeIf { it.isNotBlank() },
                ignoreKeyword = search.excludeKeyword.takeIf { it.isNotBlank() },
                keyCS = search.isCaseSensitive.takeIf { it },
                keyRegExp = search.isRegexSearchEnabled.takeIf { it },
                name = true,
                description = (!search.isTitleOnly).takeIf { it },
                extended = (!search.isTitleOnly).takeIf { it },
                channelIds = channelIds,
                genres = genres,
                times = times,
                isFree = isFree,
                durationMin = search.durationRangeMin?.let { it * 60 },
                durationMax = search.durationRangeMax?.let { it * 60 },
                avoidDuplicate = avoidDup.takeIf { it },
                periodToAvoidDuplicate = if (avoidDup) search.duplicateTitleCheckPeriodDays else null,
            ),
            reserveOption = EpgStationRuleReserveOption(
                enable = enabled,
                allowEndLack = true,
                avoidDuplicate = avoidDup,
                periodToAvoidDuplicate = if (avoidDup) search.duplicateTitleCheckPeriodDays else null,
            ),
            saveOption = recordSettings.recordingFolders.firstOrNull()?.let { folder ->
                EpgStationReserveSaveOption(directory = folder.recordingFolderPath)
            },
        )
    }

    private fun decodeWeekBitmask(week: Int): List<Int> {
        val days = (0..6).filter { (week and (1 shl it)) != 0 }
        return days.ifEmpty { (0..6).toList() }
    }
}
