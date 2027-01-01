package com.beeregg2001.komorebi.data.model

import com.google.gson.annotations.SerializedName

data class RecordedApiResponse(
    val total: Int,
    @SerializedName("recorded_programs") val recordedPrograms: List<RecordedProgram>
)

data class SeriesApiResponse(
    val total: Int,
    @SerializedName("series_list") val seriesList: List<SeriesProgram>
)

/** HonomiTV's authoritative weekly On Air classification.  Weekday is Monday = 0. */
data class OnAirSeriesApiResponse(
    @SerializedName("seasons") private val seasonsValue: List<OnAirSeason>? = emptyList(),
    @SerializedName("current_season_id") val currentSeasonId: String = "",
) {
    val seasons: List<OnAirSeason> get() = seasonsValue.orEmpty()
}

data class OnAirSeason(
    @SerializedName("season_id") val seasonId: String,
    @SerializedName("season_label") val seasonLabel: String,
    @SerializedName("is_current") val isCurrent: Boolean,
    @SerializedName("start_date") val startDate: String,
    @SerializedName("end_date") val endDate: String,
    @SerializedName("series_list") private val seriesListValue: List<OnAirSeries>? = emptyList(),
) {
    val seriesList: List<OnAirSeries> get() = seriesListValue.orEmpty()
}

data class OnAirSeries(
    val id: Int,
    val title: String,
    @SerializedName("thumbnail_recorded_program_ids") private val thumbnailRecordedProgramIdsValue: List<Int>? = emptyList(),
    @SerializedName("channel_ids") private val channelIdsValue: List<String>? = emptyList(),
    @SerializedName("recorded_episodes_count") val recordedEpisodesCount: Int = 0,
    @SerializedName("missing_episodes_count") val missingEpisodesCount: Int = 0,
    @SerializedName("partially_recorded_episodes_count") val partiallyRecordedEpisodesCount: Int = 0,
    val weekday: Int,
    @SerializedName("broadcast_time") val broadcastTime: String,
    @SerializedName("latest_broadcast_at") val latestBroadcastAt: String,
) {
    val thumbnailRecordedProgramIds: List<Int> get() = thumbnailRecordedProgramIdsValue.orEmpty()
    val channelIds: List<String> get() = channelIdsValue.orEmpty()
}

data class SeriesProgram(
    val id: Int,
    val title: String,
    val description: String = "",
    val genres: List<EpgGenre>? = null,
    @SerializedName("thumbnail_recorded_program_ids") val thumbnailRecordedProgramIds: List<Int> = emptyList(),
    @SerializedName("channel_ids") val channelIds: List<String> = emptyList(),
    @SerializedName("official_website_url") val officialWebsiteUrl: String? = null,
    @SerializedName("bangumi_subject_id") val bangumiSubjectId: Int? = null,
    @SerializedName("bangumi_subject_name") val bangumiSubjectName: String? = null,
    @SerializedName("bangumi_subject_name_cn") val bangumiSubjectNameCn: String? = null,
    @SerializedName("bangumi_subject_summary") val bangumiSubjectSummary: String? = null,
    @SerializedName("bangumi_subject_image_url") val bangumiSubjectImageUrl: String? = null,
    @SerializedName("recorded_programs_count") val recordedProgramsCount: Int = 0,
    @SerializedName("created_at") val createdAt: String = "",
    @SerializedName("updated_at") val updatedAt: String = ""
)

data class RecordedProgram(
    val id: Int,
    val title: String,
    @SerializedName("series_id") val seriesId: Int? = null,
    @SerializedName("series_broadcast_period_id") val seriesBroadcastPeriodId: Int? = null,
    @SerializedName(value = "series_name", alternate = ["seriesName", "series_title"])
    val seriesName: String? = null,
    @SerializedName("episode_number") val episodeNumber: String? = null,
    val subtitle: String? = null,
    val isEpisodic: Boolean? = false,
    val description: String,
    val detail: Map<String, String>? = null,
    @SerializedName("start_time") val startTime: String,
    @SerializedName("end_time") val endTime: String,
    val duration: Double,
    @SerializedName("recording_start_margin") val recordingStartMargin: Double = 0.0,
    @SerializedName("recording_end_margin") val recordingEndMargin: Double = 0.0,
    @SerializedName("is_partially_recorded") val isPartiallyRecorded: Boolean,
    val channel: RecordedChannel? = null,
    @SerializedName("recorded_video") val recordedVideo: RecordedVideo,
    val genres: List<EpgGenre>? = null,
    val isRecording: Boolean = false,
    val playbackPosition: Double = 0.0,
    // ★ ここから下の2行を追加するだけです ★
    val directThumbnailUrl: String? = null,
    val apiThumbnailUrl: String? = null
) {
    /** 録画の再生経路は放送チャンネルではなく、保存されたファイルのコンテナ形式で決める。 */
    val requiresRawMmtsPlayback: Boolean
        get() = recordedVideo.containerFormat.equals("MMT/TLV", ignoreCase = true)

    fun needsContainerDetail(backend: String): Boolean =
        (backend == "KONOMITV" || backend == "EPGSTATION") && recordedVideo.containerFormat.isBlank()
}

// CM区間（チャプター）のデータモデル
data class CmSection(
    @SerializedName("start_time") val startTime: Double,
    @SerializedName("end_time") val endTime: Double
)

data class RecordedChannel(
    val id: String,
    @SerializedName("network_id") val networkId: Int? = null,
    @SerializedName("service_id") val serviceId: Int? = null,
    @SerializedName("display_channel_id") val displayChannelId: String,
    val type: String,
    val name: String,
    @SerializedName("channel_number") val channelNumber: String
)

data class RecordedVideo(
    val id: Int,
    val status: String,
    @SerializedName("file_path") val filePath: String,
    @SerializedName("recording_start_time") val recordingStartTime: String? = null,
    @SerializedName("recording_end_time") val recordingEndTime: String? = null,
    val duration: Double,
    @SerializedName("container_format") val containerFormat: String,
    @SerializedName("video_codec") val videoCodec: String,
    @SerializedName(value = "primary_audio_codec", alternate = ["audio_codec"])
    val audioCodec: String,
    @SerializedName("has_key_frames") val hasKeyFrames: Boolean? = true,
    @SerializedName("thumbnail_info") val thumbnailInfo: ThumbnailInfo? = null,
    @SerializedName("cm_sections") val cmSections: List<CmSection>? = null,
    /** Local-only source text for preserving named chapter markers during playback. */
    val chapterText: String? = null,
    @SerializedName("file_hash") val fileHash: String? = null,
)

data class ThumbnailInfo(
    val version: Int,
    val tile: TileInfo?,
    @SerializedName("chapter_starts") val chapterStarts: List<Int>? = null,
    val representative: ThumbnailRepresentative? = null,
)

data class ThumbnailRepresentative(val revision: Long)

data class TileInfo(
    @SerializedName("image_width") val imageWidth: Int,
    @SerializedName("image_height") val imageHeight: Int,
    @SerializedName("tile_width") val tileWidth: Int,
    @SerializedName("tile_height") val tileHeight: Int,
    @SerializedName("column_count") val columnCount: Int,
    @SerializedName("row_count") val rowCount: Int,
    @SerializedName("interval_sec") val intervalSec: Double,
    @SerializedName("total_tiles") val totalTiles: Int
)

/** HonomiTV ローカル拡張: 録画ファイル内の指定時刻直前のキーフレーム位置解決 API のレスポンス */
data class SeekPositionResponse(
    @SerializedName("position") val position: Long,
    @SerializedName("time") val time: Double,
)
