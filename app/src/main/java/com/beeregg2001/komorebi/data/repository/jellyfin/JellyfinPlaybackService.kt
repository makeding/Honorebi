package com.beeregg2001.komorebi.data.repository.jellyfin

import android.content.Context
import com.beeregg2001.komorebi.R
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinApiException
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinAudioStreamInfo
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinDeviceProfile
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinPlaybackInfoRequest
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinPlaybackInfoResponse
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinPlaybackMethod
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinPlaybackProgressRequest
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinPlaybackStartRequest
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinPlaybackStopRequest
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinQueueItem
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinRubyCapabilities
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinServerConfig
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinSubtitleStreamInfo
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinVodPlaybackInfo
import com.beeregg2001.komorebi.data.api.jellyfin.androidTvAudioDeviceProfile
import com.beeregg2001.komorebi.data.api.jellyfin.androidTvVodDeviceProfile
import com.google.gson.Gson
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.UUID
import moe.huggy.honorebi.device.isTelevisionDevice
import moe.huggy.honorebi.data.jellyfin.MobileJellyfinProfiles

internal class JellyfinPlaybackService(
    private val context: Context,
    private val httpClient: JellyfinHttpClient,
    private val mapper: JellyfinDtoMapper,
    private val gson: Gson,
) {
    private val television by lazy { context.isTelevisionDevice() }

    suspend fun resolveVodPlayback(
        config: JellyfinServerConfig,
        itemId: String,
        startPositionTicks: Long = 0L,
    ): Result<JellyfinVodPlaybackInfo> = resolvePlaybackInternal(
        config = config,
        itemId = itemId,
        startPositionTicks = startPositionTicks,
        deviceProfile = if (television) androidTvVodDeviceProfile() else MobileJellyfinProfiles.video,
        staticStreamBasePath = "Videos",
        assumeTranscodeIsHls = true,
    )

    suspend fun resolveAudioPlayback(
        config: JellyfinServerConfig,
        itemId: String,
        startPositionTicks: Long = 0L,
    ): Result<JellyfinVodPlaybackInfo> = resolvePlaybackInternal(
        config = config,
        itemId = itemId,
        startPositionTicks = startPositionTicks,
        deviceProfile = if (television) androidTvAudioDeviceProfile() else MobileJellyfinProfiles.audio,
        staticStreamBasePath = "Audio",
        assumeTranscodeIsHls = false,
    )

    private suspend fun resolvePlaybackInternal(
        config: JellyfinServerConfig,
        itemId: String,
        startPositionTicks: Long,
        deviceProfile: JellyfinDeviceProfile,
        staticStreamBasePath: String,
        assumeTranscodeIsHls: Boolean,
    ): Result<JellyfinVodPlaybackInfo> = runCatching {
        val baseUrl = httpClient.requireReadyConfig(config)
        val cleanItemId = itemId.trim()
        if (cleanItemId.isEmpty()) {
            throw JellyfinApiException(context.getString(R.string.jellyfin_invalid_item_id))
        }
        val safeStartTicks = startPositionTicks.coerceAtLeast(0L)
        val url = baseUrl.newBuilder()
            .addPathSegments("Items/$cleanItemId/PlaybackInfo")
            .addQueryParameter("UserId", config.userId)
            .addQueryParameter("StartTimeTicks", safeStartTicks.toString())
            .addQueryParameter("IsPlayback", "true")
            .addQueryParameter("AutoOpenLiveStream", "true")
            .build()

        val bodyJson = gson.toJson(JellyfinPlaybackInfoRequest(deviceProfile = deviceProfile))
        val request = httpClient.authorizedRequestBuilder(url, baseUrl, config)
            .post(bodyJson.toRequestBody(JellyfinHttpClient.JSON_MEDIA_TYPE))
            .build()

        val payload = try {
            httpClient.executeJson<JellyfinPlaybackInfoResponse>(request)
        } catch (err: JellyfinApiException) {
            // Some Jellyfin builds (e.g. unprobed audio with empty MediaStreams) return HTTP 400
            // for POST PlaybackInfo with a DeviceProfile while GET PlaybackInfo succeeds.
            if (staticStreamBasePath == "Audio" && err.statusCode == 400) {
                val fallbackUrl = baseUrl.newBuilder()
                    .addPathSegments("Items/$cleanItemId/PlaybackInfo")
                    .addQueryParameter("UserId", config.userId)
                    .build()
                val fallbackRequest = httpClient.authorizedRequestBuilder(fallbackUrl, baseUrl, config)
                    .get()
                    .build()
                httpClient.executeJson<JellyfinPlaybackInfoResponse>(fallbackRequest)
            } else {
                throw err
            }
        }
        val mediaSource = payload.mediaSources?.firstOrNull()
            ?: throw JellyfinApiException(context.getString(R.string.jellyfin_no_media_source))

        val mediaSourceId = mediaSource.id?.takeIf { it.isNotBlank() } ?: cleanItemId
        val playSessionId = payload.playSessionId?.takeIf { it.isNotBlank() } ?: UUID.randomUUID().toString()

        val (rawStreamUrl, playMethod) = when {
            mediaSource.supportsDirectPlay == true && mediaSource.directStreamUrl.isNullOrBlank() && mediaSource.transcodingUrl.isNullOrBlank() -> {
                val directPath = "/$staticStreamBasePath/$cleanItemId/stream?Static=true&MediaSourceId=$mediaSourceId&PlaySessionId=$playSessionId"
                directPath to JellyfinPlaybackMethod.DIRECT_PLAY
            }
            mediaSource.supportsDirectPlay == true && !mediaSource.directStreamUrl.isNullOrBlank() -> {
                mediaSource.directStreamUrl to JellyfinPlaybackMethod.DIRECT_PLAY
            }
            mediaSource.supportsDirectStream == true && !mediaSource.directStreamUrl.isNullOrBlank() -> {
                mediaSource.directStreamUrl to JellyfinPlaybackMethod.DIRECT_STREAM
            }
            !mediaSource.transcodingUrl.isNullOrBlank() -> {
                mediaSource.transcodingUrl to JellyfinPlaybackMethod.TRANSCODE
            }
            !mediaSource.directStreamUrl.isNullOrBlank() -> {
                mediaSource.directStreamUrl to JellyfinPlaybackMethod.DIRECT_STREAM
            }
            mediaSource.supportsDirectPlay == true -> {
                val directPath = "/$staticStreamBasePath/$cleanItemId/stream?Static=true&MediaSourceId=$mediaSourceId&PlaySessionId=$playSessionId"
                directPath to JellyfinPlaybackMethod.DIRECT_PLAY
            }
            else -> throw JellyfinApiException(context.getString(R.string.jellyfin_playback_url_missing))
        }

        val resolvedUrl = baseUrl.resolve(rawStreamUrl)
            ?: throw JellyfinApiException(context.getString(R.string.jellyfin_playback_url_resolve_failed))

        val resolvedPathLower = resolvedUrl.encodedPath.lowercase()
        val isHls = resolvedPathLower.contains(".m3u8") ||
            resolvedPathLower.contains("/hls/") ||
            (assumeTranscodeIsHls && playMethod == JellyfinPlaybackMethod.TRANSCODE)

        val streams = mediaSource.mediaStreams.orEmpty()
        val audioStreams = streams
            .filter { it.type.equals("Audio", ignoreCase = true) && it.index != null }
            .map { stream ->
                JellyfinAudioStreamInfo(
                    index = stream.index!!,
                    language = stream.language?.takeIf { it.isNotBlank() },
                    displayTitle = stream.displayTitle?.takeIf { it.isNotBlank() }
                        ?: stream.title?.takeIf { it.isNotBlank() }
                        ?: stream.language?.takeIf { it.isNotBlank() }
                        ?: context.getString(R.string.jellyfin_audio_number, stream.index),
                    codec = stream.codec?.takeIf { it.isNotBlank() },
                    channels = stream.channels,
                    isDefault = stream.isDefault == true,
                    bitDepth = stream.bitDepth,
                    sampleRate = stream.sampleRate,
                    bitRate = stream.bitRate,
                )
            }

        val subtitleStreams = streams
            .filter { it.type.equals("Subtitle", ignoreCase = true) && it.index != null }
            .map { stream ->
                val extUrl = mapper.resolveSubtitleStreamUrl(baseUrl, cleanItemId, mediaSourceId, stream)
                JellyfinSubtitleStreamInfo(
                    index = stream.index!!,
                    language = stream.language?.takeIf { it.isNotBlank() },
                    displayTitle = stream.displayTitle?.takeIf { it.isNotBlank() }
                        ?: stream.title?.takeIf { it.isNotBlank() }
                        ?: stream.language?.takeIf { it.isNotBlank() }
                        ?: context.getString(R.string.jellyfin_subtitle_number, stream.index),
                    codec = stream.codec?.takeIf { it.isNotBlank() },
                    isDefault = stream.isDefault == true,
                    isForced = stream.isForced == true,
                    isExternal = stream.isExternal == true || extUrl != null,
                    externalUrl = extUrl,
                )
            }

        JellyfinVodPlaybackInfo(
            itemId = cleanItemId,
            streamUrl = resolvedUrl.toString(),
            mediaSourceId = mediaSourceId,
            playSessionId = playSessionId,
            isDirectPlay = playMethod == JellyfinPlaybackMethod.DIRECT_PLAY,
            playMethod = playMethod,
            isHls = isHls,
            audioStreams = audioStreams,
            subtitleStreams = subtitleStreams,
        )
    }

    suspend fun syncSessionQueue(config: JellyfinServerConfig, queue: List<JellyfinQueueItem>): Result<Unit> = runCatching {
        val baseUrl = httpClient.requireReadyConfig(config)
        val capabilitiesUrl = baseUrl.newBuilder().addPathSegments("HLrcLib/Capabilities").build()
        val capabilities = httpClient.executeJson<JellyfinRubyCapabilities>(
            httpClient.authorizedRequestBuilder(capabilitiesUrl, baseUrl, config).get().build(),
        )
        if (capabilities.sessionQueueSupported) {
            val url = baseUrl.newBuilder().addPathSegments("HLrcLib/SessionQueue").build()
            val request = httpClient.authorizedRequestBuilder(url, baseUrl, config)
                .post(gson.toJson(queue).toRequestBody(JellyfinHttpClient.JSON_MEDIA_TYPE))
                .build()
            httpClient.executeRaw(request)
        }
        Unit
    }

    suspend fun reportPlaybackStarted(
        config: JellyfinServerConfig,
        itemId: String,
        mediaSourceId: String,
        playSessionId: String,
        positionTicks: Long,
        playMethod: JellyfinPlaybackMethod,
        isPaused: Boolean = false,
        queue: List<JellyfinQueueItem>? = null,
        playlistItemId: String? = null,
    ): Result<Unit> = runCatching {
        val baseUrl = httpClient.requireReadyConfig(config)
        val url = baseUrl.newBuilder()
            .addPathSegments("Sessions/Playing")
            .build()
        val bodyJson = gson.toJson(
            JellyfinPlaybackStartRequest(
                itemId = itemId,
                mediaSourceId = mediaSourceId,
                playSessionId = playSessionId,
                positionTicks = positionTicks.coerceAtLeast(0L),
                playMethod = playMethod.apiValue,
                isPaused = isPaused,
                nowPlayingQueue = queue,
                playlistItemId = playlistItemId,
            ),
        )
        val request = httpClient.authorizedRequestBuilder(url, baseUrl, config)
            .post(bodyJson.toRequestBody(JellyfinHttpClient.JSON_MEDIA_TYPE))
            .build()
        httpClient.executeRaw(request)
        Unit
    }

    suspend fun reportPlaybackProgress(
        config: JellyfinServerConfig,
        itemId: String,
        mediaSourceId: String,
        playSessionId: String,
        positionTicks: Long,
        isPaused: Boolean,
        playMethod: JellyfinPlaybackMethod,
        queue: List<JellyfinQueueItem>? = null,
        playlistItemId: String? = null,
    ): Result<Unit> = runCatching {
        val baseUrl = httpClient.requireReadyConfig(config)
        val url = baseUrl.newBuilder()
            .addPathSegments("Sessions/Playing/Progress")
            .build()
        val bodyJson = gson.toJson(
            JellyfinPlaybackProgressRequest(
                itemId = itemId,
                mediaSourceId = mediaSourceId,
                playSessionId = playSessionId,
                positionTicks = positionTicks.coerceAtLeast(0L),
                isPaused = isPaused,
                playMethod = playMethod.apiValue,
                eventName = if (isPaused) "Pause" else "TimeUpdate",
                nowPlayingQueue = queue,
                playlistItemId = playlistItemId,
            ),
        )
        val request = httpClient.authorizedRequestBuilder(url, baseUrl, config)
            .post(bodyJson.toRequestBody(JellyfinHttpClient.JSON_MEDIA_TYPE))
            .build()
        httpClient.executeRaw(request)
        Unit
    }

    suspend fun reportPlaybackStopped(
        config: JellyfinServerConfig,
        itemId: String,
        mediaSourceId: String,
        playSessionId: String,
        positionTicks: Long,
    ): Result<Unit> = runCatching {
        val baseUrl = httpClient.requireReadyConfig(config)
        val url = baseUrl.newBuilder()
            .addPathSegments("Sessions/Playing/Stopped")
            .build()
        val bodyJson = gson.toJson(
            JellyfinPlaybackStopRequest(
                itemId = itemId,
                mediaSourceId = mediaSourceId,
                playSessionId = playSessionId,
                positionTicks = positionTicks.coerceAtLeast(0L),
            ),
        )
        val request = httpClient.authorizedRequestBuilder(url, baseUrl, config)
            .post(bodyJson.toRequestBody(JellyfinHttpClient.JSON_MEDIA_TYPE))
            .build()
        httpClient.executeRaw(request)
        Unit
    }
}
