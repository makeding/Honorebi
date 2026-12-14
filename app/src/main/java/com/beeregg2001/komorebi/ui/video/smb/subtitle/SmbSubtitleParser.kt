package com.beeregg2001.komorebi.ui.video.smb.subtitle

import java.nio.ByteBuffer
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction

object SmbSubtitleParser {
    private val assAlignRegex = Regex("""\{\\an([1-9])\}""")
    private val assTagBlockRegex = Regex("""\{[^}]*\}""")
    private val assDrawingTagRegex = Regex("""\{\\p([1-9]\d*)[^}]*\}""")
    private val htmlTagRegex = Regex("""</?(?:i|b|u|s|font|span|ruby|rt|rp)(?:\s+[^>]*)?>""", RegexOption.IGNORE_CASE)
    private val srtTimeRegex = Regex(
        """(\d{1,2}):(\d{2}):(\d{2})[,.](\d{1,3})\s*-->\s*(\d{1,2}):(\d{2}):(\d{2})[,.](\d{1,3})"""
    )

    fun isSupportedSubtitleFile(name: String): Boolean {
        val ext = name.substringAfterLast('.', "").lowercase()
        return ext == "ass" || ext == "ssa" || ext == "srt"
    }

    fun decodeBytes(bytes: ByteArray): String {
        if (bytes.size >= 3 && bytes[0] == 0xEF.toByte() && bytes[1] == 0xBB.toByte() && bytes[2] == 0xBF.toByte()) {
            return String(bytes, 3, bytes.size - 3, Charsets.UTF_8)
        }
        if (bytes.size >= 2 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte()) {
            return String(bytes, 2, bytes.size - 2, Charsets.UTF_16LE)
        }
        if (bytes.size >= 2 && bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte()) {
            return String(bytes, 2, bytes.size - 2, Charsets.UTF_16BE)
        }
        return runCatching {
            val decoder = Charsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
            decoder.decode(ByteBuffer.wrap(bytes)).toString()
        }.getOrElse {
            val fallback = runCatching { Charset.forName("windows-31j") }
                .recoverCatching { Charset.forName("Shift_JIS") }
                .getOrDefault(Charsets.UTF_8)
            String(bytes, fallback)
        }
    }

    fun parse(fileName: String, bytes: ByteArray): List<SmbSubtitleCue> {
        val content = decodeBytes(bytes)
        return when (fileName.substringAfterLast('.', "").lowercase()) {
            "ass", "ssa" -> parseAss(content)
            "srt" -> parseSrt(content)
            else -> emptyList()
        }
    }

    fun parseSrt(content: String): List<SmbSubtitleCue> {
        val normalized = content.replace("\r\n", "\n").replace('\r', '\n')
        val blocks = normalized.split(Regex("""\n{2,}"""))
        val cues = mutableListOf<SmbSubtitleCue>()
        for (block in blocks) {
            val lines = block.lines().map { it.trimEnd() }.dropWhile { it.isBlank() }
            if (lines.isEmpty()) continue
            val timeLineIndex = lines.indexOfFirst { srtTimeRegex.containsMatchIn(it) }
            if (timeLineIndex < 0) continue
            val match = srtTimeRegex.find(lines[timeLineIndex]) ?: continue
            val startMs = toMs(
                match.groupValues[1],
                match.groupValues[2],
                match.groupValues[3],
                match.groupValues[4].padEnd(3, '0').take(3),
            )
            val endMs = toMs(
                match.groupValues[5],
                match.groupValues[6],
                match.groupValues[7],
                match.groupValues[8].padEnd(3, '0').take(3),
            )
            if (endMs <= startMs) continue
            val rawText = lines.drop(timeLineIndex + 1).joinToString("\n")
            val align = extractVerticalAlign(rawText, SmbSubtitleVerticalAlign.BOTTOM)
            val cleanText = cleanDialogueText(rawText)
            if (cleanText.isNotEmpty()) {
                cues.add(SmbSubtitleCue(startMs = startMs, endMs = endMs, text = cleanText, verticalAlign = align))
            }
        }
        return cues.sortedBy { it.startMs }
    }

    fun parseAss(content: String): List<SmbSubtitleCue> {
        val normalized = content.replace("\r\n", "\n").replace('\r', '\n')
        var section = ""
        var styleFormat = emptyList<String>()
        val styleAlignments = mutableMapOf<String, SmbSubtitleVerticalAlign>()
        var eventFormat = listOf("Layer", "Start", "End", "Style", "Name", "MarginL", "MarginR", "MarginV", "Effect", "Text")
        val cues = mutableListOf<SmbSubtitleCue>()

        for (rawLine in normalized.lineSequence()) {
            val line = rawLine.trimStart()
            if (line.isEmpty() || line.startsWith(';')) continue
            if (line.startsWith('[') && line.endsWith(']')) {
                section = line.lowercase()
                continue
            }
            when (section) {
                "[v4+ styles]", "[v4 styles]" -> {
                    when {
                        line.startsWith("Format:", ignoreCase = true) -> {
                            styleFormat = line.substringAfter(':').split(',').map { it.trim().lowercase() }
                        }
                        line.startsWith("Style:", ignoreCase = true) -> {
                            val parts = line.substringAfter(':').split(',')
                            val nameIdx = styleFormat.indexOf("name")
                            val alignIdx = styleFormat.indexOf("alignment")
                            if (nameIdx >= 0 && alignIdx >= 0 && nameIdx < parts.size && alignIdx < parts.size) {
                                val styleName = parts[nameIdx].trim()
                                val alignCode = parts[alignIdx].trim().toIntOrNull()
                                if (styleName.isNotEmpty() && alignCode != null) {
                                    styleAlignments[styleName] = assAlignmentToVertical(alignCode)
                                }
                            }
                        }
                    }
                }
                "[events]" -> {
                    when {
                        line.startsWith("Format:", ignoreCase = true) -> {
                            eventFormat = line.substringAfter(':').split(',').map { it.trim() }
                        }
                        line.startsWith("Dialogue:", ignoreCase = true) -> {
                            val fieldCount = eventFormat.size.coerceAtLeast(1)
                            val fields = line.substringAfter(':').split(',', limit = fieldCount)
                            if (fields.size < fieldCount) continue
                            val startIdx = eventFormat.indexOfFirst { it.equals("Start", ignoreCase = true) }
                            val endIdx = eventFormat.indexOfFirst { it.equals("End", ignoreCase = true) }
                            val styleIdx = eventFormat.indexOfFirst { it.equals("Style", ignoreCase = true) }
                            val textIdx = eventFormat.indexOfFirst { it.equals("Text", ignoreCase = true) }
                            if (startIdx < 0 || endIdx < 0 || textIdx < 0) continue

                            val startMs = parseAssTimestamp(fields[startIdx].trim()) ?: continue
                            val endMs = parseAssTimestamp(fields[endIdx].trim()) ?: continue
                            if (endMs <= startMs) continue

                            val rawText = fields[textIdx]
                            if (assDrawingTagRegex.containsMatchIn(rawText)) continue
                            val styleAlign = if (styleIdx >= 0 && styleIdx < fields.size) {
                                styleAlignments[fields[styleIdx].trim()] ?: SmbSubtitleVerticalAlign.BOTTOM
                            } else {
                                SmbSubtitleVerticalAlign.BOTTOM
                            }
                            val align = extractVerticalAlign(rawText, styleAlign)
                            val cleanText = cleanDialogueText(rawText)
                            if (cleanText.isNotEmpty()) {
                                cues.add(SmbSubtitleCue(startMs = startMs, endMs = endMs, text = cleanText, verticalAlign = align))
                            }
                        }
                    }
                }
            }
        }
        return cues.sortedBy { it.startMs }
    }

    fun activeCuesAt(
        cues: List<SmbSubtitleCue>,
        positionMs: Long,
        shiftMs: Long,
    ): List<SmbSubtitleCue> {
        if (cues.isEmpty()) return emptyList()
        val effectiveTimeMs = positionMs - shiftMs
        return cues.filter { effectiveTimeMs in it.startMs until it.endMs }
    }

    private fun parseAssTimestamp(raw: String): Long? {
        val parts = raw.split(':')
        if (parts.size != 3) return null
        val hours = parts[0].toLongOrNull() ?: return null
        val minutes = parts[1].toLongOrNull() ?: return null
        val secParts = parts[2].split('.')
        if (secParts.size != 2) return null
        val seconds = secParts[0].toLongOrNull() ?: return null
        val centis = secParts[1].padEnd(2, '0').take(2).toLongOrNull() ?: return null
        return ((hours * 3600L) + (minutes * 60L) + seconds) * 1000L + (centis * 10L)
    }

    private fun toMs(h: String, m: String, s: String, ms: String): Long {
        val hours = h.toLongOrNull() ?: 0L
        val minutes = m.toLongOrNull() ?: 0L
        val seconds = s.toLongOrNull() ?: 0L
        val millis = ms.toLongOrNull() ?: 0L
        return ((hours * 3600L) + (minutes * 60L) + seconds) * 1000L + millis
    }

    private fun extractVerticalAlign(
        rawText: String,
        fallback: SmbSubtitleVerticalAlign,
    ): SmbSubtitleVerticalAlign {
        val code = assAlignRegex.find(rawText)?.groupValues?.getOrNull(1)?.toIntOrNull()
        return if (code != null) assAlignmentToVertical(code) else fallback
    }

    private fun assAlignmentToVertical(code: Int): SmbSubtitleVerticalAlign = when (code) {
        7, 8, 9 -> SmbSubtitleVerticalAlign.TOP
        4, 5, 6 -> SmbSubtitleVerticalAlign.MIDDLE
        else -> SmbSubtitleVerticalAlign.BOTTOM
    }

    private fun cleanDialogueText(rawText: String): String {
        return rawText
            .replace("\\N", "\n")
            .replace("\\n", "\n")
            .replace("\\h", "\u00A0")
            .replace(assTagBlockRegex, "")
            .replace(htmlTagRegex, "")
            .lines()
            .joinToString("\n") { it.trim() }
            .trim()
    }
}
