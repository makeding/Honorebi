@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package com.beeregg2001.komorebi.ui.subtitle

import android.content.Context
import android.graphics.Bitmap
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.decoder.DecoderInputBuffer
import androidx.media3.exoplayer.BaseRenderer
import androidx.media3.exoplayer.RendererCapabilities
import androidx.media3.exoplayer.source.MediaSource
import androidx.compose.ui.geometry.Rect
import com.beeregg2001.komorebi.NativeLib
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

class AssTrackController(context: Context) : AutoCloseable {
    private val native = NativeLib()
    private val handle = native.openAssRenderer(SubtitleFontFiles.installFont(context, SubtitleFontFiles.DEFAULT_ID))
    private val selected = MutableStateFlow(false)
    val active = selected.asStateFlow()
    private val changes = MutableStateFlow(0L)
    val revision = changes.asStateFlow()

    @Synchronized fun header(data: ByteArray) { native.setAssHeader(handle, data); changes.value++ }
    @Synchronized fun resetTrack() { native.resetAssTrack(handle); changes.value++ }
    @Synchronized fun font(name: String, data: ByteArray) { native.addAssFont(handle, name, data); changes.value++ }
    @Synchronized fun data(data: ByteArray) { native.setAssData(handle, data); changes.value++ }
    @Synchronized fun sample(data: ByteArray, startMs: Long, durationMs: Long) {
        native.addAssSample(handle, data, startMs, durationMs); changes.value++
    }
    @Synchronized fun flush() { native.flushAss(handle); changes.value++ }
    @Synchronized fun style(scale: Float, mode: Int) = native.setAssStyle(handle, scale, mode)
    @Synchronized fun render(bitmap: Bitmap, positionMs: Long, obstacles: List<Rect>, progress: Float) =
        renderAssFrame(native, handle, bitmap, positionMs, obstacles, progress)
    fun setSelected(value: Boolean) { selected.value = value }
    @Synchronized override fun close() = native.closeAssRenderer(handle)
}

class AssTrackRenderer(private val controller: AssTrackController) : BaseRenderer(C.TRACK_TYPE_TEXT) {
    private val buffer = DecoderInputBuffer(DecoderInputBuffer.BUFFER_REPLACEMENT_MODE_NORMAL)
    private val holder = formatHolder
    private var ended = false
    private var matroska = false
    private var offsetUs = 0L

    override fun getName() = "LibassTextRenderer"

    override fun supportsFormat(format: Format): Int = RendererCapabilities.create(
        if (format.sampleMimeType == MimeTypes.TEXT_SSA && format.cryptoType == C.CRYPTO_TYPE_NONE)
            C.FORMAT_HANDLED else C.FORMAT_UNSUPPORTED_TYPE,
    )

    override fun onStreamChanged(formats: Array<out Format>, startPositionUs: Long, offsetUs: Long, mediaPeriodId: MediaSource.MediaPeriodId) {
        this.offsetUs = offsetUs
        val initialization = formats[0].initializationData
        matroska = initialization.size >= 2
        if (matroska) controller.header(initialization[1]) else controller.resetTrack()
        controller.setSelected(true)
    }

    override fun onPositionReset(positionUs: Long, joining: Boolean, sampleStreamIsResetToKeyFrame: Boolean) {
        ended = false
    }

    override fun onDisabled() {
        controller.setSelected(false)
        controller.flush()
    }

    override fun isEnded() = ended
    override fun isReady() = true

    override fun render(positionUs: Long, elapsedRealtimeUs: Long) {
        while (!ended) {
            buffer.clear()
            when (readSource(holder, buffer, 0)) {
                C.RESULT_NOTHING_READ -> return
                C.RESULT_BUFFER_READ -> {
                    if (buffer.isEndOfStream) { ended = true; return }
                    buffer.flip()
                    val source = checkNotNull(buffer.data)
                    val bytes = ByteArray(source.remaining())
                    source.get(bytes)
                    if (matroska) {
                        val line = bytes.toString(Charsets.UTF_8)
                        val match = MATROSKA_DIALOGUE.matchEntire(line) ?: continue
                        val duration = parseAssTime(match.groupValues[1])
                        controller.sample(match.groupValues[2].toByteArray(Charsets.UTF_8), (buffer.timeUs - offsetUs) / 1000, duration)
                    } else {
                        controller.data(bytes)
                    }
                }
            }
        }
    }

    private fun parseAssTime(value: String): Long {
        val parts = value.split(':', '.')
        return parts[0].toLong() * 3_600_000 + parts[1].toLong() * 60_000 +
            parts[2].toLong() * 1_000 + parts[3].toLong() * 10
    }

    companion object {
        private val MATROSKA_DIALOGUE = Regex("(?s)Dialogue: [^,]+,([^,]+),(.*)")
    }
}
