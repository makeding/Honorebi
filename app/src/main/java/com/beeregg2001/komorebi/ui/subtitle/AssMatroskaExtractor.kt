@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package com.beeregg2001.komorebi.ui.subtitle

import androidx.media3.extractor.ExtractorInput
import androidx.media3.extractor.mkv.EbmlProcessor
import androidx.media3.extractor.mkv.MatroskaExtractor
import androidx.media3.extractor.text.SubtitleParser

class AssMatroskaExtractor(
    private val controller: AssTrackController,
    parser: SubtitleParser.Factory,
    flags: Int = 0,
) : MatroskaExtractor(parser, flags) {
    private var fileName = ""
    private var mimeType = ""
    private var fileData: ByteArray? = null

    override fun getElementType(id: Int): Int = when (id) {
        ATTACHMENTS, ATTACHED_FILE -> EbmlProcessor.ELEMENT_TYPE_MASTER
        FILE_NAME, FILE_MIME -> EbmlProcessor.ELEMENT_TYPE_STRING
        FILE_DATA -> EbmlProcessor.ELEMENT_TYPE_BINARY
        else -> super.getElementType(id)
    }

    override fun isLevel1Element(id: Int): Boolean = id == ATTACHMENTS || super.isLevel1Element(id)

    override fun startMasterElement(id: Int, contentPosition: Long, contentSize: Long) {
        when (id) {
            ATTACHMENTS -> Unit
            ATTACHED_FILE -> { fileName = ""; mimeType = ""; fileData = null }
            else -> super.startMasterElement(id, contentPosition, contentSize)
        }
    }

    override fun endMasterElement(id: Int) {
        if (id == ATTACHED_FILE) {
            val extension = fileName.substringAfterLast('.', "").lowercase()
            if (mimeType.lowercase() in FONT_MIME_TYPES || extension in FONT_EXTENSIONS) {
                fileData?.let { controller.font(fileName, it) }
            }
            fileData = null
        } else if (id != ATTACHMENTS) super.endMasterElement(id)
    }

    override fun stringElement(id: Int, value: String) {
        when (id) {
            FILE_NAME -> fileName = value
            FILE_MIME -> mimeType = value
            else -> super.stringElement(id, value)
        }
    }

    override fun binaryElement(id: Int, contentSize: Int, input: ExtractorInput) {
        if (id == FILE_DATA) {
            fileData = ByteArray(contentSize).also { input.readFully(it, 0, contentSize) }
        } else super.binaryElement(id, contentSize, input)
    }

    companion object {
        private const val ATTACHMENTS = 0x1941A469
        private const val ATTACHED_FILE = 0x61A7
        private const val FILE_NAME = 0x466E
        private const val FILE_MIME = 0x4660
        private const val FILE_DATA = 0x465C
        private val FONT_EXTENSIONS = setOf("ttf", "otf", "ttc", "woff", "woff2")
        private val FONT_MIME_TYPES = setOf("font/ttf", "font/otf", "font/sfnt", "font/collection",
            "application/x-truetype-font", "application/x-font-truetype", "application/vnd.ms-opentype",
            "application/x-font-opentype", "application/font-woff", "font/woff", "font/woff2")
    }
}
