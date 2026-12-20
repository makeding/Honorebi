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
    @SerializedName("SubtitleProfiles") val subtitleProfiles: List<JellyfinSubtitleProfile> = emptyList(),
)

data class JellyfinSubtitleProfile(
    @SerializedName("Format") val format: String,
    @SerializedName("Method") val method: String = "External",
)

fun androidTvVodDeviceProfile(): JellyfinDeviceProfile = JellyfinDeviceProfile(
    name = "Honorebi Android TV",
    maxStreamingBitrate = 140_000_000L,
    directPlayProfiles = listOf(
        JellyfinDirectPlayProfile(
            container = "mp4,m4v,mkv,ts,mpegts,webm",
            type = "Video",
            videoCodec = "h264,hevc,h265,av1,vp9",
            audioCodec = "aac,ac3,eac3,flac,mp3,opus,vorbis",
        ),
    ),
    transcodingProfiles = listOf(
        JellyfinTranscodingProfile(
            container = "ts",
            type = "Video",
            videoCodec = "h264",
            audioCodec = "aac",
            protocol = "hls",
            context = "Streaming",
            minSegments = 1,
            breakOnNonKeyFrames = true,
        ),
    ),
    subtitleProfiles = listOf(
        JellyfinSubtitleProfile(format = "vtt", method = "External"),
        JellyfinSubtitleProfile(format = "srt", method = "External"),
        JellyfinSubtitleProfile(format = "subrip", method = "External"),
        JellyfinSubtitleProfile(format = "ass", method = "External"),
        JellyfinSubtitleProfile(format = "ssa", method = "External"),
        JellyfinSubtitleProfile(format = "pgssub", method = "Embed"),
        JellyfinSubtitleProfile(format = "dvdsub", method = "Embed"),
    ),
)

fun androidTvAudioDeviceProfile(): JellyfinDeviceProfile = JellyfinDeviceProfile(
    name = "Honorebi Android TV Audio",
    maxStreamingBitrate = 140_000_000L,
    directPlayProfiles = listOf(
        JellyfinDirectPlayProfile(
            container = "flac,alac,mp3,aac,m4a,m4b,mp4,ogg,oga,opus,webm,weba,wav,wma,dsf,dff,aiff,aif,mka,wv,ape",
            type = "Audio",
            videoCodec = null,
            audioCodec = null,
        ),
    ),
    transcodingProfiles = listOf(
        JellyfinTranscodingProfile(
            container = "ts",
            type = "Audio",
            videoCodec = null,
            audioCodec = "aac",
            protocol = "hls",
            context = "Streaming",
            minSegments = 1,
            breakOnNonKeyFrames = true,
        ),
        JellyfinTranscodingProfile(
            container = "mp3",
            type = "Audio",
            videoCodec = null,
            audioCodec = "mp3",
            protocol = "http",
            context = "Streaming",
            minSegments = null,
            breakOnNonKeyFrames = null,
        ),
        JellyfinTranscodingProfile(
            container = "aac",
            type = "Audio",
            videoCodec = null,
            audioCodec = "aac",
            protocol = "http",
            context = "Streaming",
            minSegments = null,
            breakOnNonKeyFrames = null,
        ),
    ),
    subtitleProfiles = emptyList(),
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
    @SerializedName("VideoCodec") val videoCodec: String? = "h264",
    @SerializedName("AudioCodec") val audioCodec: String = "aac",
    @SerializedName("Protocol") val protocol: String = "hls",
    @SerializedName("Context") val context: String = "Streaming",
    @SerializedName("MinSegments") val minSegments: Int? = 1,
    @SerializedName("BreakOnNonKeyFrames") val breakOnNonKeyFrames: Boolean? = true,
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
    @SerializedName("RunTimeTicks") val runTimeTicks: Long? = null,
    @SerializedName("Bitrate") val bitrate: Long? = null,
    @SerializedName("MediaStreams") val mediaStreams: List<JellyfinMediaStreamDto>? = null,
)

data class JellyfinMediaStreamDto(
    @SerializedName("Index") val index: Int? = null,
    @SerializedName("Type") val type: String? = null,
    @SerializedName("Codec") val codec: String? = null,
    @SerializedName("Language") val language: String? = null,
    @SerializedName("DisplayTitle") val displayTitle: String? = null,
    @SerializedName("Title") val title: String? = null,
    @SerializedName("IsDefault") val isDefault: Boolean? = null,
    @SerializedName("IsForced") val isForced: Boolean? = null,
    @SerializedName("IsExternal") val isExternal: Boolean? = null,
    @SerializedName("DeliveryMethod") val deliveryMethod: String? = null,
    @SerializedName("DeliveryUrl") val deliveryUrl: String? = null,
    @SerializedName("Channels") val channels: Int? = null,
    @SerializedName("BitDepth") val bitDepth: Int? = null,
    @SerializedName("SampleRate") val sampleRate: Int? = null,
    @SerializedName("BitRate") val bitRate: Int? = null,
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
 * Music and Playlists libraries are supported alongside Video/Live TV; Books remain skipped.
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

    val PHASE1_SKIPPED_TYPES: Set<String> = setOf(BOOKS)

    fun isSupportedInPhase1(collectionType: String?): Boolean =
        collectionType == null || collectionType.lowercase() !in PHASE1_SKIPPED_TYPES
}

// --- VOD Items, Seasons, Episodes ---

data class JellyfinItemsResponse(
    @SerializedName("Items") val items: List<JellyfinVodItemDto>? = null,
    @SerializedName("TotalRecordCount") val totalRecordCount: Int? = null,
)

data class JellyfinAudioVariantResponse(
    @SerializedName("instrumental") val instrumental: Boolean,
    @SerializedName("item") val item: JellyfinVodItemDto?,
)

data class JellyfinAudioVariant(val instrumental: Boolean, val item: JellyfinVodItem?)

data class JellyfinUserDataDto(
    @SerializedName("PlaybackPositionTicks") val playbackPositionTicks: Long? = null,
    @SerializedName("PlayedPercentage") val playedPercentage: Double? = null,
    @SerializedName("Played") val played: Boolean? = null,
    @SerializedName("IsFavorite") val isFavorite: Boolean? = null,
    @SerializedName("UnplayedItemCount") val unplayedItemCount: Int? = null,
    @SerializedName("LastPlayedDate") val lastPlayedDate: String? = null,
)

data class JellyfinVodItemDto(
    @SerializedName("Id") val id: String? = null,
    @SerializedName("Name") val name: String? = null,
    @SerializedName("Type") val type: String? = null,
    @SerializedName("Overview") val overview: String? = null,
    @SerializedName("PrimaryImageAspectRatio") val primaryImageAspectRatio: Double? = null,
    @SerializedName("ImageTags") val imageTags: Map<String, String>? = null,
    @SerializedName("BackdropImageTags") val backdropImageTags: List<String>? = null,
    @SerializedName("ParentLogoItemId") val parentLogoItemId: String? = null,
    @SerializedName("ParentLogoImageTag") val parentLogoImageTag: String? = null,
    @SerializedName("RunTimeTicks") val runTimeTicks: Long? = null,
    @SerializedName("UserData") val userData: JellyfinUserDataDto? = null,
    @SerializedName("SeriesId") val seriesId: String? = null,
    @SerializedName("SeriesName") val seriesName: String? = null,
    @SerializedName("SeasonId") val seasonId: String? = null,
    @SerializedName("SeasonName") val seasonName: String? = null,
    @SerializedName("IndexNumber") val indexNumber: Int? = null,
    @SerializedName("ParentIndexNumber") val parentIndexNumber: Int? = null,
    @SerializedName("ProductionYear") val productionYear: Int? = null,
    @SerializedName("CommunityRating") val communityRating: Float? = null,
    @SerializedName("Path") val path: String? = null,
    @SerializedName("MediaSources") val mediaSources: List<JellyfinMediaSourceDto>? = null,
    @SerializedName("Artists") val artists: List<String>? = null,
    @SerializedName("AlbumArtist") val albumArtist: String? = null,
    @SerializedName("AlbumId") val albumId: String? = null,
    @SerializedName("Album") val album: String? = null,
    @SerializedName("AlbumPrimaryImageTag") val albumPrimaryImageTag: String? = null,
    @SerializedName("ChildCount") val childCount: Int? = null,
    @SerializedName("HasLyrics") val hasLyrics: Boolean? = null,
)

data class JellyfinVodItem(
    val id: String,
    val name: String,
    val type: String,
    val overview: String = "",
    val primaryImageAspectRatio: Double? = null,
    val hasPrimaryImage: Boolean = false,
    val hasBackdropImage: Boolean = false,
    val hasLogoImage: Boolean = false,
    val hasBannerImage: Boolean = false,
    val logoItemId: String? = null,
    val runTimeTicks: Long? = null,
    val playbackPositionTicks: Long = 0L,
    val playedPercentage: Double? = null,
    val played: Boolean = false,
    val lastPlayedDate: String? = null,
    val seriesId: String? = null,
    val seriesName: String? = null,
    val seasonId: String? = null,
    val seasonName: String? = null,
    val indexNumber: Int? = null,
    val parentIndexNumber: Int? = null,
    val productionYear: Int? = null,
    val communityRating: Float? = null,
    val unplayedItemCount: Int? = null,
    val path: String? = null,
    val artists: List<String> = emptyList(),
    val albumArtist: String? = null,
    val albumId: String? = null,
    val albumName: String? = null,
    val isFavorite: Boolean = false,
    val primaryImageTag: String? = null,
    val albumPrimaryImageTag: String? = null,
    val audioCodec: String? = null,
    val bitDepth: Int? = null,
    val sampleRate: Int? = null,
    val channels: Int? = null,
    val audioBitrate: Int? = null,
    val childCount: Int? = null,
    val hasLyrics: Boolean = false,
) {
    val durationMs: Long
        get() = ((runTimeTicks ?: 0L) / TICKS_PER_MS).coerceAtLeast(0L)

    val playbackPositionMs: Long
        get() = (playbackPositionTicks / TICKS_PER_MS).coerceAtLeast(0L)

    val progressFraction: Float?
        get() {
            playedPercentage?.let { pct ->
                if (pct > 0.0) return (pct / 100.0).toFloat().coerceIn(0f, 1f)
            }
            val total = runTimeTicks ?: 0L
            if (total > 0L && playbackPositionTicks > 0L) {
                return (playbackPositionTicks.toDouble() / total.toDouble()).toFloat().coerceIn(0f, 1f)
            }
            return null
        }

    val isSeries: Boolean
        get() = type.equals(TYPE_SERIES, ignoreCase = true)

    val isSeason: Boolean
        get() = type.equals(TYPE_SEASON, ignoreCase = true)

    val isEpisode: Boolean
        get() = type.equals(TYPE_EPISODE, ignoreCase = true)

    val isMusicAlbum: Boolean
        get() = type.equals(TYPE_MUSIC_ALBUM, ignoreCase = true)

    val isMusicArtist: Boolean
        get() = type.equals(TYPE_MUSIC_ARTIST, ignoreCase = true)

    val isAudio: Boolean
        get() = type.equals(TYPE_AUDIO, ignoreCase = true)

    val isPlaylist: Boolean
        get() = type.equals(TYPE_PLAYLIST, ignoreCase = true)

    val displayArtist: String
        get() = artists.joinToString(", ").ifBlank { albumArtist.orEmpty() }

    val effectiveArtworkItemId: String
        get() = if (hasPrimaryImage) id else if (isAudio && !albumId.isNullOrBlank()) albumId else id

    companion object {
        const val TICKS_PER_MS = 10_000L
        const val TYPE_MOVIE = "Movie"
        const val TYPE_SERIES = "Series"
        const val TYPE_SEASON = "Season"
        const val TYPE_EPISODE = "Episode"
        const val TYPE_VIDEO = "Video"
        const val TYPE_MUSIC_ALBUM = "MusicAlbum"
        const val TYPE_MUSIC_ARTIST = "MusicArtist"
        const val TYPE_AUDIO = "Audio"
        const val TYPE_PLAYLIST = "Playlist"
    }
}

data class JellyfinVodPage(
    val items: List<JellyfinVodItem>,
    val totalRecordCount: Int,
)

enum class JellyfinPlaybackMethod(val apiValue: String) {
    DIRECT_PLAY("DirectPlay"),
    DIRECT_STREAM("DirectStream"),
    TRANSCODE("Transcode"),
}

data class JellyfinAudioStreamInfo(
    val index: Int,
    val language: String? = null,
    val displayTitle: String,
    val codec: String? = null,
    val channels: Int? = null,
    val isDefault: Boolean = false,
    val bitDepth: Int? = null,
    val sampleRate: Int? = null,
    val bitRate: Int? = null,
)

data class JellyfinSubtitleStreamInfo(
    val index: Int,
    val language: String? = null,
    val displayTitle: String,
    val codec: String? = null,
    val isDefault: Boolean = false,
    val isForced: Boolean = false,
    val isExternal: Boolean = false,
    val externalUrl: String? = null,
)

data class JellyfinVodPlaybackInfo(
    val itemId: String,
    val streamUrl: String,
    val mediaSourceId: String,
    val playSessionId: String,
    val isDirectPlay: Boolean,
    val playMethod: JellyfinPlaybackMethod,
    val isHls: Boolean,
    val audioStreams: List<JellyfinAudioStreamInfo> = emptyList(),
    val subtitleStreams: List<JellyfinSubtitleStreamInfo> = emptyList(),
)

// --- Sessions/Playing ---

data class JellyfinQueueItem(
    @SerializedName("Id") val id: String,
    @SerializedName("PlaylistItemId") val playlistItemId: String,
)

data class JellyfinPlaybackStartRequest(
    @SerializedName("ItemId") val itemId: String,
    @SerializedName("MediaSourceId") val mediaSourceId: String,
    @SerializedName("PlaySessionId") val playSessionId: String,
    @SerializedName("PositionTicks") val positionTicks: Long,
    @SerializedName("PlayMethod") val playMethod: String,
    @SerializedName("IsPaused") val isPaused: Boolean = false,
    @SerializedName("CanSeek") val canSeek: Boolean = true,
    @SerializedName("NowPlayingQueue") val nowPlayingQueue: List<JellyfinQueueItem>? = null,
    @SerializedName("PlaylistItemId") val playlistItemId: String? = null,
)

data class JellyfinPlaybackProgressRequest(
    @SerializedName("ItemId") val itemId: String,
    @SerializedName("MediaSourceId") val mediaSourceId: String,
    @SerializedName("PlaySessionId") val playSessionId: String,
    @SerializedName("PositionTicks") val positionTicks: Long,
    @SerializedName("IsPaused") val isPaused: Boolean,
    @SerializedName("PlayMethod") val playMethod: String,
    @SerializedName("CanSeek") val canSeek: Boolean = true,
    @SerializedName("EventName") val eventName: String = "TimeUpdate",
    @SerializedName("NowPlayingQueue") val nowPlayingQueue: List<JellyfinQueueItem>? = null,
    @SerializedName("PlaylistItemId") val playlistItemId: String? = null,
)

data class JellyfinPlaybackStopRequest(
    @SerializedName("ItemId") val itemId: String,
    @SerializedName("MediaSourceId") val mediaSourceId: String,
    @SerializedName("PlaySessionId") val playSessionId: String,
    @SerializedName("PositionTicks") val positionTicks: Long,
)

// --- Audio/{itemId}/Lyrics ---

data class JellyfinLyricsMetadataDto(
    @SerializedName("Artist") val artist: String? = null,
    @SerializedName("Album") val album: String? = null,
    @SerializedName("Title") val title: String? = null,
    @SerializedName("Author") val author: String? = null,
    @SerializedName("Length") val length: Long? = null,
    @SerializedName("IsSynced") val isSynced: Boolean? = null,
)

data class JellyfinLyricLineDto(
    @SerializedName("Start") val start: Long? = null,
    @SerializedName("Text") val text: String? = null,
)

data class JellyfinLyricsResponse(
    @SerializedName("Metadata") val metadata: JellyfinLyricsMetadataDto? = null,
    @SerializedName("Lyrics") val lyrics: List<JellyfinLyricLineDto>? = null,
)

data class JellyfinRubySpan(
    @SerializedName("text") val text: String,
    @SerializedName("ruby") val ruby: String? = null,
)

data class JellyfinRubyCapabilities(
    @SerializedName("rubySupported") val rubySupported: Boolean = false,
    @SerializedName("sessionQueueSupported") val sessionQueueSupported: Boolean = false,
)
data class JellyfinRubyResponse(@SerializedName("lines") val lines: List<List<JellyfinRubySpan>>)

data class JellyfinLyricLine(
    val startTicks: Long? = null,
    val text: String,
    val ruby: List<JellyfinRubySpan> = emptyList(),
) {
    val startMs: Long?
        get() = startTicks?.let { (it / JellyfinVodItem.TICKS_PER_MS).coerceAtLeast(0L) }
}

// --- Error ---

data class JellyfinErrorResponse(
    @SerializedName("Message") val message: String? = null,
)
