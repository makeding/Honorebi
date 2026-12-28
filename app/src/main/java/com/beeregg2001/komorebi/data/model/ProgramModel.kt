package com.beeregg2001.komorebi.data.model

/**
 * UI表示に特化した、計算済みのチャンネル状態。
 */
data class UiChannelState(
    val channel: Channel,
    val displayChannelId: String,
    val name: String,
    val programTitle: String,
    val progress: Float,
    val hasProgram: Boolean,
    val jikkyoForce: Int? = null, // ★勢い情報を追加
    val hasPaidProgram: Boolean = false
)

data class LiveRowState(
    val genreId: String,
    val genreLabel: String,
    val channels: List<UiChannelState>
)

// --- 以下、既存のモデル定義 ---
data class EpgChannelResponse(
    val channels: List<EpgChannelWrapper>,
    @com.google.gson.annotations.SerializedName("source_errors") val sourceErrors: Map<String, String?> = emptyMap(),
)
data class EpgChannelWrapper(val channel: EpgChannel, val programs: List<EpgProgram>)
data class EpgChannel(
    val id: String, val display_channel_id: String, val network_id: Int? = null, val service_id: Int? = null,
    val transport_stream_id: Int? = null, val remocon_id: Int? = null, val channel_number: String = "",
    val type: String, val name: String, val jikkyo_force: Int? = null, val is_subchannel: Boolean = false,
    val is_radiochannel: Boolean = false, val is_watchable: Boolean = false,
    val source: String = "Broadcast", val capabilities: ChannelCapabilities = ChannelCapabilities(),
    val has_paid_program: Boolean = false,
)
data class EpgProgram(
    val id: String, val channel_id: String, val network_id: Int? = null, val service_id: Int? = null,
    val event_id: Int? = null, val title: String, val description: String, val extended: String? = null,
    val detail: Map<String, String>?, val start_time: String, val end_time: String,
    val duration: Int, val is_free: Boolean, val genres: List<EpgGenre>?, val video_type: String?,
    val audio_type: String?, val audio_sampling_rate: String?, val source: String = "Broadcast",
    val is_scrambled: Boolean? = null,
    val gguide_image_id: String? = null,
    val gguideImageUrl: String? = null
)
data class EpgGenre(val major: String, val middle: String)

enum class ToruCountLevel {
    NORMAL,
    MANY,
    SO_MANY,
    FESTIVAL,
}

@androidx.annotation.Keep
data class ToruCount(
    val count: Int = 0,
    @com.google.gson.annotations.SerializedName("highlight_base") val highlightBase: Int? = null,
) {
    fun level(): ToruCountLevel {
        val base = highlightBase?.takeIf { it > 0 } ?: return ToruCountLevel.NORMAL
        val ratio = count.toDouble() / base.toDouble()
        return when {
            ratio >= 12.0 -> ToruCountLevel.FESTIVAL
            ratio >= 6.0 -> ToruCountLevel.SO_MANY
            ratio >= 3.0 -> ToruCountLevel.MANY
            else -> ToruCountLevel.NORMAL
        }
    }
}

@androidx.annotation.Keep
data class ToruRankingResponse(
    val total: Int = 0,
    val programs: List<EpgProgram> = emptyList(),
)

@androidx.annotation.Keep
data class VideoAvailableChannel(
    @com.google.gson.annotations.SerializedName("service_id") val serviceId: Int = 0,
    @com.google.gson.annotations.SerializedName("channel_name") val channelName: String = "",
    @com.google.gson.annotations.SerializedName("network_id") val networkId: Int = 0,
    @com.google.gson.annotations.SerializedName("channel_type") val channelType: String = "",
    @com.google.gson.annotations.SerializedName("remocon_id") val remoconId: Int? = null,
    @com.google.gson.annotations.SerializedName("is_subchannel") val isSubchannel: Boolean = false,
)
