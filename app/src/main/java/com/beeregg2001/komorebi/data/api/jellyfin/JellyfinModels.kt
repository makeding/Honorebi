package com.beeregg2001.komorebi.data.api.jellyfin

import com.google.gson.annotations.SerializedName

/**
 * Exception representing a user-safe Jellyfin communication or protocol failure.
 */
class JellyfinApiException(
    message: String,
    val statusCode: Int? = null,
    cause: Throwable? = null,
) : Exception(message, cause)

// --- AuthenticateByName ---

data class JellyfinAuthenticateRequest(
    @SerializedName("Username") val username: String,
    @SerializedName("Pw") val password: String,
)

data class JellyfinAuthResponse(
    @SerializedName("User") val user: JellyfinUserDto? = null,
    @SerializedName("AccessToken") val accessToken: String? = null,
    @SerializedName("ServerId") val serverId: String? = null,
)

data class JellyfinUserDto(
    @SerializedName("Id") val id: String? = null,
    @SerializedName("Name") val name: String? = null,
)

data class JellyfinAuthResult(
    val userId: String,
    val username: String,
    val accessToken: String,
    val serverId: String? = null,
)

// --- LiveTv/Channels ---

data class JellyfinChannelsResponse(
    @SerializedName("Items") val items: List<JellyfinChannelDto>? = null,
    @SerializedName("TotalRecordCount") val totalRecordCount: Int? = null,
)

data class JellyfinChannelDto(
    @SerializedName("Id") val id: String? = null,
    @SerializedName("Name") val name: String? = null,
    @SerializedName("Number") val number: String? = null,
    @SerializedName("SortName") val sortName: String? = null,
    @SerializedName("ChannelType") val channelType: String? = null,
    @SerializedName("ImageTags") val imageTags: Map<String, String>? = null,
    @SerializedName("CurrentProgram") val currentProgram: JellyfinProgramDto? = null,
)

// --- LiveTv/Programs ---

data class JellyfinProgramsResponse(
    @SerializedName("Items") val items: List<JellyfinProgramDto>? = null,
    @SerializedName("TotalRecordCount") val totalRecordCount: Int? = null,
)

data class JellyfinProgramDto(
    @SerializedName("Id") val id: String? = null,
    @SerializedName("ChannelId") val channelId: String? = null,
    @SerializedName("Name") val name: String? = null,
    @SerializedName("Overview") val overview: String? = null,
    @SerializedName("StartDate") val startDate: String? = null,
    @SerializedName("EndDate") val endDate: String? = null,
    @SerializedName("Genres") val genres: List<String>? = null,
    @SerializedName("EpisodeTitle") val episodeTitle: String? = null,
)

// --- Items/{id}/PlaybackInfo ---

data class JellyfinPlaybackInfoRequest(
    @SerializedName("DeviceProfile") val deviceProfile: JellyfinDeviceProfile = JellyfinDeviceProfile(),
)

data class JellyfinDeviceProfile(
    @SerializedName("Name") val name: String = "Honorebi",
    @SerializedName("MaxStreamingBitrate") val maxStreamingBitrate: Long = 140_000_000L,
    @SerializedName("DirectPlayProfiles") val directPlayProfiles: List<JellyfinDirectPlayProfile> = listOf(
        JellyfinDirectPlayProfile(container = "ts,mp4,mkv,mpegts", type = "Video"),
    ),
    @SerializedName("TranscodingProfiles") val transcodingProfiles: List<JellyfinTranscodingProfile> = listOf(
        JellyfinTranscodingProfile(),
    ),
    @SerializedName("SubtitleProfiles") val subtitleProfiles: List<Any> = emptyList(),
)

data class JellyfinDirectPlayProfile(
    @SerializedName("Container") val container: String? = null,
    @SerializedName("Type") val type: String = "Video",
    @SerializedName("VideoCodec") val videoCodec: String? = null,
    @SerializedName("AudioCodec") val audioCodec: String? = null,
)

data class JellyfinTranscodingProfile(
    @SerializedName("Container") val container: String = "ts",
    @SerializedName("Type") val type: String = "Video",
    @SerializedName("VideoCodec") val videoCodec: String = "h264",
    @SerializedName("AudioCodec") val audioCodec: String = "aac",
    @SerializedName("Protocol") val protocol: String = "hls",
    @SerializedName("Context") val context: String = "Streaming",
    @SerializedName("MinSegments") val minSegments: Int = 1,
    @SerializedName("BreakOnNonKeyFrames") val breakOnNonKeyFrames: Boolean = true,
)

data class JellyfinPlaybackInfoResponse(
    @SerializedName("MediaSources") val mediaSources: List<JellyfinMediaSourceDto>? = null,
    @SerializedName("PlaySessionId") val playSessionId: String? = null,
)

data class JellyfinMediaSourceDto(
    @SerializedName("Id") val id: String? = null,
    @SerializedName("Path") val path: String? = null,
    @SerializedName("Protocol") val protocol: String? = null,
    @SerializedName("Container") val container: String? = null,
    @SerializedName("TranscodingUrl") val transcodingUrl: String? = null,
    @SerializedName("DirectStreamUrl") val directStreamUrl: String? = null,
    @SerializedName("LiveStreamId") val liveStreamId: String? = null,
    @SerializedName("SupportsDirectPlay") val supportsDirectPlay: Boolean? = null,
    @SerializedName("SupportsDirectStream") val supportsDirectStream: Boolean? = null,
    @SerializedName("SupportsTranscoding") val supportsTranscoding: Boolean? = null,
)

// --- UserViews ---

data class JellyfinUserViewsResponse(
    @SerializedName("Items") val items: List<JellyfinUserViewDto>? = null,
    @SerializedName("TotalRecordCount") val totalRecordCount: Int? = null,
)

data class JellyfinUserViewDto(
    @SerializedName("Id") val id: String? = null,
    @SerializedName("Name") val name: String? = null,
    @SerializedName("CollectionType") val collectionType: String? = null,
    @SerializedName("Type") val type: String? = null,
)

/**
 * Standard Jellyfin CollectionType values for UserViews filtering.
 * Phase 1 skips Music libraries cleanly while remaining extensible for Phase 2 VOD/library browsing.
 */
object JellyfinCollectionType {
    const val LIVE_TV = "livetv"
    const val MOVIES = "movies"
    const val TV_SHOWS = "tvshows"
    const val MUSIC = "music"
    const val MUSIC_VIDEOS = "musicvideos"
    const val HOME_VIDEOS = "homevideos"
    const val BOX_SETS = "boxsets"
    const val PLAYLISTS = "playlists"
    const val BOOKS = "books"

    val PHASE1_SKIPPED_TYPES: Set<String> = setOf(MUSIC)

    fun isSupportedInPhase1(collectionType: String?): Boolean =
        collectionType == null || collectionType.lowercase() !in PHASE1_SKIPPED_TYPES
}

// --- Error ---

data class JellyfinErrorResponse(
    @SerializedName("Message") val message: String? = null,
)
