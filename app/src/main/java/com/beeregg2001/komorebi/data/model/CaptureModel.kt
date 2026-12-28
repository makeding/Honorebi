package com.beeregg2001.komorebi.data.model

import com.google.gson.annotations.SerializedName

data class CapturesResponse(
    val captures: List<CaptureItem> = emptyList(),
    val programs: List<CaptureProgramItem> = emptyList(),
    @SerializedName("next_cursor") val nextCursor: String? = null,
)

data class CaptureItem(
    val id: Int,
    @SerializedName("file_hash") val fileHash: String,
    @SerializedName("file_size") val fileSize: Long = 0L,
    @SerializedName("captured_at") val capturedAt: String,
    @SerializedName("broadcast_at") val broadcastAt: String? = null,
    @SerializedName("image_width") val imageWidth: Int = 0,
    @SerializedName("image_height") val imageHeight: Int = 0,
    @SerializedName("metadata_status") val metadataStatus: String = "Parsed",
    @SerializedName("playback_position") val playbackPosition: Double? = null,
    @SerializedName("caption_text") val captionText: String? = null,
    @SerializedName("is_caption_composited") val isCaptionComposited: Boolean = false,
    @SerializedName("is_comment_composited") val isCommentComposited: Boolean = false,
    @SerializedName("capture_program_id") val captureProgramId: Int? = null,
    @SerializedName("is_favorite") val isFavorite: Boolean? = null,
    @SerializedName("tag_ids") val tagIds: List<Int>? = null,
)

data class CaptureProgramItem(
    val id: Int,
    @SerializedName("network_id") val networkId: Int = 0,
    @SerializedName("service_id") val serviceId: Int = 0,
    @SerializedName("event_id") val eventId: Int = 0,
    @SerializedName("start_time") val startTime: String = "",
    @SerializedName("end_time") val endTime: String? = null,
    val duration: Double? = null,
    val title: String = "",
    val description: String = "",
    val channel: CaptureChannelItem? = null,
    @SerializedName("recorded_program_ids") val recordedProgramIds: List<Int> = emptyList(),
)

data class CaptureProgramsResponse(
    val programs: List<CaptureProgramAlbumItem> = emptyList(),
    @SerializedName("next_cursor") val nextCursor: String? = null,
)

data class CaptureProgramAlbumItem(
    val id: Int,
    @SerializedName("network_id") val networkId: Int = 0,
    @SerializedName("service_id") val serviceId: Int = 0,
    @SerializedName("event_id") val eventId: Int = 0,
    @SerializedName("start_time") val startTime: String = "",
    @SerializedName("end_time") val endTime: String? = null,
    val duration: Double? = null,
    val title: String = "",
    val description: String = "",
    val channel: CaptureChannelItem? = null,
    @SerializedName("recorded_program_ids") val recordedProgramIds: List<Int> = emptyList(),
    @SerializedName("capture_count") val captureCount: Int = 0,
    @SerializedName("cover_capture") val coverCapture: CaptureItem,
)

data class CaptureChannelItem(
    val id: String,
    @SerializedName("display_channel_id") val displayChannelId: String = "",
    val name: String = "",
    val type: String = "",
)

data class CaptureTagItem(
    val id: Int,
    val name: String,
    @SerializedName("capture_count") val captureCount: Int = 0,
    @SerializedName("created_at") val createdAt: String = "",
    @SerializedName("updated_at") val updatedAt: String = "",
)

data class CaptureTagRequest(
    val name: String,
)

data class CaptureIDsRequest(
    @SerializedName("capture_ids") val captureIds: List<Int>,
)

data class CaptureDeleteResult(
    @SerializedName("deleted_capture_ids") val deletedCaptureIds: List<Int> = emptyList(),
    @SerializedName("failed_capture_ids") val failedCaptureIds: List<Int> = emptyList(),
)
