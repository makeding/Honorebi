package com.beeregg2001.komorebi.media.playback

import android.util.Log
import android.content.Context
import android.media.MediaCodecList
import android.media.MediaFormat
import dagger.hilt.android.qualifiers.ApplicationContext
import com.beeregg2001.komorebi.R
import com.beeregg2001.komorebi.data.SettingsRepository
import com.beeregg2001.komorebi.data.model.Channel
import com.beeregg2001.komorebi.data.model.RecordedProgram
import com.beeregg2001.komorebi.data.model.StreamQuality
import com.beeregg2001.komorebi.data.model.StreamSource
import com.beeregg2001.komorebi.data.repository.EpgStationRepository
import com.beeregg2001.komorebi.data.repository.RecordProvider
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import kotlinx.coroutines.flow.first
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The one owner of the persisted EDCB quality catalogue.
 *
 * Consumers still choose their source-specific and program-specific entries here, so a cached
 * EDCB list can never accidentally expose an HLS quality for direct, MMTS, or TS playback.
 */
@Singleton
class PlaybackQualityCatalog @Inject constructor(
    @ApplicationContext private val context: Context,
    private val settingsRepository: SettingsRepository,
    private val recordProvider: RecordProvider,
    private val epgStation: dagger.Lazy<EpgStationRepository>,
    private val gson: Gson,
) {
    suspend fun live(source: StreamSource, isEdcbDirect: Boolean): List<StreamQuality> = when (source) {
        StreamSource.EDCB -> if (isEdcbDirect) directQuality() else edcbQualities(
            selectedQuality = settingsRepository.liveQuality.first(),
        )
        StreamSource.EPGSTATION -> epgStation.get().getLiveStreamQualities()
        StreamSource.KONOMITV -> StreamQuality.DEFAULT_QUALITIES
        StreamSource.MIRAKURUN -> directQuality()
    }

    suspend fun recorded(program: RecordedProgram?): List<StreamQuality> {
        return when (settingsRepository.backendType.first()) {
            "EPGSTATION" -> when {
                program?.requiresRawMmtsPlayback == true -> listOf(StreamQuality.recordedRawMmts())
                program?.recordedVideo?.containerFormat == "MPEG-TS" -> listOf(StreamQuality.originalMpegTs())
                else -> directQuality()
            }
            "EDCB" -> if (settingsRepository.edcbRecordPlayMethod.first() == "DIRECT") {
                directQuality()
            } else {
                edcbQualities(settingsRepository.videoQuality.first())
            }
            "KONOMITV" -> when {
                program?.requiresRawMmtsPlayback == true -> buildMmtRecordedQualities(program)
                program?.let(::supportsOriginalMpegTsQuality) == true ->
                    listOf(StreamQuality.originalMpegTs()) + StreamQuality.DEFAULT_QUALITIES
                else -> StreamQuality.DEFAULT_QUALITIES
            }
            else -> directQuality()
        }
    }

    /** Explicit settings refresh. The catalogue remains the only cache writer. */
    suspend fun refreshEdcb(): List<StreamQuality> = runCatching {
        recordProvider.getStreamQualities()
    }.onFailure { Log.w(TAG, "Failed to refresh EDCB stream qualities", it) }
        .getOrDefault(emptyList())
        .also { qualities ->
            if (qualities.isNotEmpty()) {
                settingsRepository.saveString(
                    SettingsRepository.AVAILABLE_STREAM_QUALITIES,
                    gson.toJson(qualities),
                )
            }
        }

    /** Used by Settings while it observes DataStore; this intentionally never performs I/O. */
    fun settings(
        backend: String,
        cachedJson: String,
        selectedLiveQuality: String,
        selectedVideoQuality: String,
        dynamicQualities: List<StreamQuality>?,
    ): List<StreamQuality> {
        if (backend == "EPGSTATION") return dynamicQualities.orEmpty()
        if (backend != "EDCB") return StreamQuality.DEFAULT_QUALITIES
        return dynamicQualities?.takeIf { it.isNotEmpty() }
            ?: parse(cachedJson).takeIf { it.isNotEmpty() }
            ?: selectedFallbacks(selectedLiveQuality, selectedVideoQuality)
    }

    private suspend fun edcbQualities(selectedQuality: String): List<StreamQuality> {
        parse(settingsRepository.availableStreamQualities.first())
            .takeIf { it.isNotEmpty() }
            ?.let { return it }

        return refreshEdcb()
            .takeIf { it.isNotEmpty() }
            ?: selectedFallbacks(selectedQuality, "").firstOrNull()
            ?.let(::listOf)
            ?: StreamQuality.DEFAULT_QUALITIES
    }

    private fun parse(json: String): List<StreamQuality> = runCatching {
        gson.fromJson<List<StreamQuality>>(json, STREAM_QUALITY_LIST_TYPE).orEmpty()
    }.getOrDefault(emptyList())

    private fun selectedFallbacks(first: String, second: String): List<StreamQuality> =
        listOf(first, second)
            .filter { it.isNotBlank() }
            .distinct()
            .map { StreamQuality(label = context.getString(R.string.player_quality_setting, it), value = it, isRawTs = false) }
            .ifEmpty { StreamQuality.DEFAULT_QUALITIES }

    private fun directQuality() = listOf(
        StreamQuality(label = context.getString(R.string.player_quality_direct), value = "direct", isRawTs = true),
    )

    private companion object {
        const val TAG = "PlaybackQualityCatalog"
        val STREAM_QUALITY_LIST_TYPE = object : TypeToken<List<StreamQuality>>() {}.type
    }
}

private val hasMpeg2VideoDecoder by lazy {
    MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos.any { codec ->
        !codec.isEncoder && codec.supportedTypes.any { it.equals(MediaFormat.MIMETYPE_VIDEO_MPEG2, ignoreCase = true) }
    }
}

internal fun Channel.needsMpeg2Transcoding(): Boolean =
    programPresent?.videoCodec == "mpeg2" && !hasMpeg2VideoDecoder

internal fun supportsOriginalMpegTsQuality(program: RecordedProgram): Boolean =
    !program.isRecording &&
        program.recordedVideo.status.equals("Recorded", ignoreCase = true) &&
        program.recordedVideo.containerFormat.equals("MPEG-TS", ignoreCase = true)

internal fun buildMmtRecordedQualities(program: RecordedProgram): List<StreamQuality> =
    listOf(StreamQuality.recordedRawMmts()) +
        if (!program.isRecording && program.recordedVideo.status.equals("Recorded", ignoreCase = true)) {
            listOf(StreamQuality.recordedCopyHls())
        } else {
            emptyList()
        } + StreamQuality.DEFAULT_QUALITIES
