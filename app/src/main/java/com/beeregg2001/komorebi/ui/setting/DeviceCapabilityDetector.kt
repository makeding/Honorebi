package com.beeregg2001.komorebi.ui.setting

import android.content.Context
import android.media.AudioManager
import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.media.MediaFormat
import android.os.Build
import android.view.Display
import android.view.WindowManager

import androidx.media3.common.PlaybackException
import com.beeregg2001.komorebi.data.model.Channel
import com.beeregg2001.komorebi.data.model.RecordedProgram

data class DeviceCapabilityReport(
    val deviceName: String,
    val androidVersion: String,
    val hevcDecoders: List<String>,
    val maxReportedMode: String?,
    val supportsHevcMain10: Boolean,
    val supports4k60: Boolean,
    val supports8k30: Boolean,
    val supports8k60: Boolean,
    val supportsBs4kDirect: Boolean,
    val supportsBs8kDirect: Boolean,
    val hdrTypes: List<String>,
    val maxReportedAudioChannels: Int?
)

object DeviceCapabilityDetector {
    private const val BROADCAST_FPS = 60_000.0 / 1001

    private data class VideoMode(val width: Int, val height: Int, val fps: Double) {
        val label: String = "${width}x${height} @ ${if (fps == BROADCAST_FPS) "59.94" else fps.toInt()}fps"
    }

    private val mode8k60 = VideoMode(7680, 4320, 60.0)
    private val mode8k30 = VideoMode(7680, 4320, 30.0)
    private val mode4k60 = VideoMode(3840, 2160, 60.0)
    private val bs8k = mode8k60.copy(fps = BROADCAST_FPS)
    private val bs4k = mode4k60.copy(fps = BROADCAST_FPS)
    private val probeModes = listOf(
        mode8k60, bs8k, mode8k30,
        VideoMode(4096, 2160, 60.0),
        mode4k60, bs4k,
        VideoMode(3840, 2160, 30.0),
        VideoMode(1920, 1080, 60.0)
    )

    private const val FALLBACK_PREFS_NAME = "raw_mmts_direct_fallback"
    private const val KEY_BS8K_UNSUPPORTED = "bs8k_direct_unsupported"
    private const val KEY_BS4K_UNSUPPORTED = "bs4k_direct_unsupported"

    private fun fallbackPrefs(context: Context) =
        context.applicationContext.getSharedPreferences(FALLBACK_PREFS_NAME, Context.MODE_PRIVATE)

    private fun fallbackKey(isBs8k: Boolean): String =
        if (isBs8k) KEY_BS8K_UNSUPPORTED else KEY_BS4K_UNSUPPORTED

    fun isDirectUnsupported(context: Context, isBs8k: Boolean): Boolean =
        fallbackPrefs(context).getBoolean(fallbackKey(isBs8k), false)

    fun markDirectUnsupported(context: Context, isBs8k: Boolean) {
        fallbackPrefs(context).edit().putBoolean(fallbackKey(isBs8k), true).apply()
    }

    fun clearDirectUnsupported(context: Context, isBs8k: Boolean) {
        val prefs = fallbackPrefs(context)
        val key = fallbackKey(isBs8k)
        if (prefs.getBoolean(key, false)) {
            prefs.edit().remove(key).apply()
        }
    }

    fun isBs8kChannel(channel: Channel): Boolean {
        if (!channel.type.equals("BS4K", ignoreCase = true)) return false
        return channel.serviceId == 102L ||
            channel.channelNumber == "102" ||
            channel.displayChannelId.equals("bs4k102", ignoreCase = true) ||
            channel.programPresent?.videoResolution.equals("4320p", ignoreCase = true) ||
            channel.name.contains("BS8K", ignoreCase = true)
    }

    fun isBs8kProgram(program: RecordedProgram): Boolean {
        val ch = program.channel ?: return false
        if (!ch.type.equals("BS4K", ignoreCase = true)) return false
        return ch.serviceId == 102 ||
            ch.channelNumber == "102" ||
            ch.displayChannelId.equals("bs4k102", ignoreCase = true) ||
            ch.name.contains("BS8K", ignoreCase = true)
    }

    fun shouldPreferRawMmtsForChannel(context: Context, channel: Channel): Boolean =
        !isDirectUnsupported(context, isBs8kChannel(channel))

    fun shouldPreferRawMmtsForRecording(context: Context, program: RecordedProgram): Boolean =
        !isDirectUnsupported(context, isBs8kProgram(program))

    /**
     * True only when playback failed due to device decoder capability/initialization limits
     * (never for network, HTTP, signal/rain fade, or container I/O errors).
     */
    fun isCapabilityRelatedError(error: PlaybackException): Boolean {
        val errorName = error.errorCodeName.uppercase()
        if (errorName.contains("DECOD") || errorName.contains("FORMAT_EXCEEDS_CAPABILITIES")) {
            return true
        }
        return generateSequence(error.cause) { it.cause }
            .any { cause ->
                val name = cause.javaClass.name
                name.contains("MediaCodec", ignoreCase = true) ||
                    cause.message?.contains("codec capabilities", ignoreCase = true) == true ||
                    cause.message?.contains("format exceeds", ignoreCase = true) == true
            }
    }

    fun detect(context: Context): DeviceCapabilityReport {
        val hevcCapabilities = runCatching {
            MediaCodecList(MediaCodecList.ALL_CODECS).codecInfos
                .asSequence()
                .filterNot { it.isEncoder }
                .mapNotNull { codecInfo ->
                    val hevcType = codecInfo.supportedTypes.firstOrNull {
                        it.equals(MediaFormat.MIMETYPE_VIDEO_HEVC, ignoreCase = true)
                    } ?: return@mapNotNull null
                    runCatching { codecInfo to codecInfo.getCapabilitiesForType(hevcType) }.getOrNull()
                }
                .toList()
        }.getOrDefault(emptyList())

        fun MediaCodecInfo.CodecCapabilities.supports(mode: VideoMode): Boolean =
            runCatching {
                videoCapabilities?.areSizeAndRateSupported(
                    mode.width,
                    mode.height,
                    mode.fps
                ) == true
            }.getOrDefault(false)

        fun supports(mode: VideoMode) = hevcCapabilities.any { (_, caps) -> caps.supports(mode) }

        val main10Profiles = buildSet {
            add(MediaCodecInfo.CodecProfileLevel.HEVCProfileMain10)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                add(MediaCodecInfo.CodecProfileLevel.HEVCProfileMain10HDR10)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                add(MediaCodecInfo.CodecProfileLevel.HEVCProfileMain10HDR10Plus)
            }
        }
        val main10Decoders = hevcCapabilities.filter { (_, capabilities) ->
            capabilities.profileLevels.any { it.profile in main10Profiles }
        }
        // BS broadcasts use 60000/1001p. Profile and rate must belong to the same decoder.
        fun supportsBroadcast(mode: VideoMode) = main10Decoders.any { (_, caps) -> caps.supports(mode) }

        val hdrTypes = runCatching {
            displayFor(context)?.hdrCapabilities?.supportedHdrTypes
                ?.let(::hdrTypeLabels)
                .orEmpty()
        }.getOrDefault(emptyList())

        val maxAudioChannels = runCatching {
            val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
            audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
                .flatMap { it.channelCounts.asIterable() }
                .maxOrNull()
        }.getOrNull()

        return DeviceCapabilityReport(
            deviceName = listOf(Build.MANUFACTURER, Build.MODEL)
                .filter { it.isNotBlank() }
                .joinToString(" "),
            androidVersion = "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})",
            hevcDecoders = hevcCapabilities.map { it.first.name }.distinct(),
            maxReportedMode = probeModes.firstOrNull(::supports)?.label,
            supportsHevcMain10 = main10Decoders.isNotEmpty(),
            supports4k60 = supports(mode4k60),
            supports8k30 = supports(mode8k30),
            supports8k60 = supports(mode8k60),
            supportsBs4kDirect = supportsBroadcast(bs4k),
            supportsBs8kDirect = supportsBroadcast(bs8k),
            hdrTypes = hdrTypes,
            maxReportedAudioChannels = maxAudioChannels
        )
    }

    private fun displayFor(context: Context): Display? {
        val display = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            context.display
        } else {
            @Suppress("DEPRECATION")
            (context.getSystemService(Context.WINDOW_SERVICE) as? WindowManager)?.defaultDisplay
        }
        return display?.takeIf(Display::isValid)
    }

    internal fun hdrTypeLabels(supportedHdrTypes: IntArray): List<String> = buildList {
        supportedHdrTypes.forEach { hdrType ->
            val label = when (hdrType) {
                Display.HdrCapabilities.HDR_TYPE_HLG -> "HLG"
                Display.HdrCapabilities.HDR_TYPE_HDR10 -> "HDR10"
                Display.HdrCapabilities.HDR_TYPE_HDR10_PLUS -> "HDR10+"
                Display.HdrCapabilities.HDR_TYPE_DOLBY_VISION -> "Dolby Vision"
                else -> null
            }
            if (label != null && label !in this) add(label)
        }
    }
}
