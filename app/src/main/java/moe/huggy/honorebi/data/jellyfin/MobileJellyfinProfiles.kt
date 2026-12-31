@file:OptIn(androidx.media3.common.util.UnstableApi::class)

package moe.huggy.honorebi.data.jellyfin

import android.media.MediaCodecList
import androidx.media3.decoder.ffmpeg.FfmpegLibrary
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinDirectPlayProfile
import com.beeregg2001.komorebi.data.api.jellyfin.androidTvAudioDeviceProfile
import com.beeregg2001.komorebi.data.api.jellyfin.androidTvVodDeviceProfile

/** Keep the shared Media3 transcode/subtitle paths, but advertise only local decoders. */
internal object MobileJellyfinProfiles {
    private val decoders = MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos
        .filterNot { it.isEncoder }.flatMap { it.supportedTypes.asList() }.toSet()

    private val audioCodecs = mapOf(
        "aac" to "audio/mp4a-latm", "mp3" to "audio/mpeg", "flac" to "audio/flac",
        "opus" to "audio/opus", "vorbis" to "audio/vorbis", "alac" to "audio/alac",
        "ac3" to "audio/ac3", "eac3" to "audio/eac3", "dts" to "audio/vnd.dts",
        "truehd" to "audio/true-hd",
    ).filterValues { it in decoders || FfmpegLibrary.supportsFormat(it) }.keys.joinToString(",")

    val video = androidTvVodDeviceProfile().let { shared ->
        val codecs = mapOf(
            "h264" to "video/avc", "hevc" to "video/hevc", "h265" to "video/hevc",
            "av1" to "video/av01", "vp9" to "video/x-vnd.on2.vp9",
        ).filterValues { it in decoders }.keys.joinToString(",")
        shared.copy(
            name = "Honorebi Android Mobile",
            directPlayProfiles = shared.directPlayProfiles.map { it.copy(videoCodec = codecs, audioCodec = audioCodecs) },
        )
    }

    val audio = androidTvAudioDeviceProfile().copy(
        name = "Honorebi Android Mobile Audio",
        directPlayProfiles = listOf(
            JellyfinDirectPlayProfile(
                type = "Audio", container = "flac,mp3,aac,m4a,m4b,mp4,ogg,oga,opus,webm,weba,mka",
                audioCodec = audioCodecs,
            ),
            JellyfinDirectPlayProfile(type = "Audio", container = "wav"),
        ),
    )
}
