@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package com.beeregg2001.komorebi.ui.subtitle

import android.net.Uri
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.extractor.Extractor
import androidx.media3.extractor.ExtractorsFactory
import androidx.media3.extractor.mkv.MatroskaExtractor
import androidx.media3.extractor.text.SubtitleParser

class AssExtractorsFactory(private val controller: AssTrackController) : ExtractorsFactory {
    private val delegate = DefaultExtractorsFactory().experimentalSetTextTrackTranscodingEnabled(false)

    override fun createExtractors(): Array<Extractor> = replace(delegate.createExtractors())

    override fun createExtractors(uri: Uri, responseHeaders: Map<String, List<String>>): Array<Extractor> =
        replace(delegate.createExtractors(uri, responseHeaders))

    private fun replace(extractors: Array<Extractor>): Array<Extractor> = extractors.map {
        if (it is MatroskaExtractor) AssMatroskaExtractor(controller, SubtitleParser.Factory.UNSUPPORTED,
            MatroskaExtractor.FLAG_EMIT_RAW_SUBTITLE_DATA) else it
    }.toTypedArray()
}
