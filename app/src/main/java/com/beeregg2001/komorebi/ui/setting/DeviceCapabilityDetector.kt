package com.beeregg2001.komorebi.ui.setting

import android.content.Context
import android.media.AudioManager
import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.media.MediaFormat
import android.os.Build
import android.view.Display
import android.view.WindowManager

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
