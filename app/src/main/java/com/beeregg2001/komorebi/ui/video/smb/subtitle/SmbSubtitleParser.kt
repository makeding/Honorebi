package com.beeregg2001.komorebi.ui.video.smb.subtitle

import java.nio.ByteBuffer
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction
import kotlin.math.abs

object SmbSubtitleParser {
    private val assAlignRegex = Regex("""\\an([1-9])""")
    private val assLegacyAlignRegex = Regex("""\\a([1-9]|1[01])(?!\d)""")
    private val assFontNameRegex = Regex("""\\fn([^\\}]+)""")
    private val assFontSizeRegex = Regex("""\\fs(\d+(?:\.\d+)?)""")
    private val assBoldRegex = Regex("""\\b(\d+)""")
    private val assItalicRegex = Regex("""\\i([01])""")
    private val assUnderlineRegex = Regex("""\\u([01])""")
    private val assStrikeOutRegex = Regex("""\\s([01])""")
    private val assPrimaryColorRegex = Regex("""\\(?:1c|c)(&H[0-9A-Fa-f]+&?)""")
    private val assOutlineColorRegex = Regex("""\\3c(&H[0-9A-Fa-f]+&?)""")
    private val assRotateZRegex = Regex("""\\frz?(-?\d+(?:\.\d+)?)""")
    private val assPosRegex = Regex("""\\pos\(\s*(-?\d+(?:\.\d+)?)\s*,\s*(-?\d+(?:\.\d+)?)\s*\)""")
    private val assTagBlockRegex = Regex("""\{([^}]*)\}""")
    private val assDrawingTagRegex = Regex("""\{\\p([1-9]\d*)[^}]*\}""")
    private val htmlTagRegex = Regex("""</?(?:i|b|u|s|font|span|ruby|rt|rp|c)(?:\.[^>\s]+)?(?:\s+[^>]*)?>""", RegexOption.IGNORE_CASE)
    private val htmlBoldOpenRegex = Regex("""<b(?:\s+[^>]*)?>""", RegexOption.IGNORE_CASE)
    private val htmlItalicOpenRegex = Regex("""<i(?:\s+[^>]*)?>""", RegexOption.IGNORE_CASE)
    private val htmlUnderlineOpenRegex = Regex("""<u(?:\s+[^>]*)?>""", RegexOption.IGNORE_CASE)
    private val htmlStrikeOpenRegex = Regex("""<s(?:\s+[^>]*)?>""", RegexOption.IGNORE_CASE)
    private val htmlFontColorRegex = Regex("""<font[^>]*color\s*=\s*["']?([^"'\s>]+)["']?[^>]*>""", RegexOption.IGNORE_CASE)
    private val srtTimeRegex = Regex(
        """(\d{1,2}):(\d{2}):(\d{2})[,.](\d{1,3})\s*-->\s*(\d{1,2}):(\d{2}):(\d{2})[,.](\d{1,3})"""
    )
    private val vttTimeRegex = Regex(
        """(?:(\d{1,2}):)?(\d{2}):(\d{2})\.(\d{1,3})\s*-->\s*(?:(\d{1,2}):)?(\d{2}):(\d{2})\.(\d{1,3})"""
    )

    fun isSupportedSubtitleFile(name: String): Boolean {
        val ext = name.substringAfterLast('.', "").lowercase()
        return ext == "ass" || ext == "ssa" || ext == "srt" || ext == "vtt"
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
            "vtt" -> parseVtt(content)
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
            val cuesToAdd = buildMarkupCue(startMs, endMs, rawText)
            if (cuesToAdd != null) cues.add(cuesToAdd)
        }
        return cues.sortedBy { it.startMs }
    }

    fun parseVtt(content: String): List<SmbSubtitleCue> {
        val normalized = content.replace("\r\n", "\n").replace('\r', '\n')
        val blocks = normalized.split(Regex("""\n{2,}"""))
        val cues = mutableListOf<SmbSubtitleCue>()
        for (block in blocks) {
            val lines = block.lines().map { it.trimEnd() }.dropWhile { it.isBlank() }
            if (lines.isEmpty()) continue
            val firstLine = lines.first().trim()
            if (firstLine.startsWith("WEBVTT") || firstLine.startsWith("NOTE") || firstLine.startsWith("STYLE") || firstLine.startsWith("REGION")) {
                continue
            }
            val timeLineIndex = lines.indexOfFirst { vttTimeRegex.containsMatchIn(it) }
            if (timeLineIndex < 0) continue
            val timeLine = lines[timeLineIndex]
            val match = vttTimeRegex.find(timeLine) ?: continue
            val startMs = toMs(
                match.groupValues[1].ifEmpty { "0" },
                match.groupValues[2],
                match.groupValues[3],
                match.groupValues[4].padEnd(3, '0').take(3),
            )
            val endMs = toMs(
                match.groupValues[5].ifEmpty { "0" },
                match.groupValues[6],
                match.groupValues[7],
                match.groupValues[8].padEnd(3, '0').take(3),
            )
            if (endMs <= startMs) continue
            val settingsText = timeLine.substringAfter(match.value, "").trim()
            val hAlign = when {
                settingsText.contains("align:start", ignoreCase = true) ||
                    settingsText.contains("align:left", ignoreCase = true) -> SmbSubtitleHorizontalAlign.LEFT
                settingsText.contains("align:end", ignoreCase = true) ||
                    settingsText.contains("align:right", ignoreCase = true) -> SmbSubtitleHorizontalAlign.RIGHT
                else -> SmbSubtitleHorizontalAlign.CENTER
            }
            val rawText = lines.drop(timeLineIndex + 1).joinToString("\n")
            val cue = buildMarkupCue(startMs, endMs, rawText, defaultHorizontal = hAlign)
            if (cue != null) cues.add(cue)
        }
        return cues.sortedBy { it.startMs }
    }

    private fun buildMarkupCue(
        startMs: Long,
        endMs: Long,
        rawText: String,
        defaultVertical: SmbSubtitleVerticalAlign = SmbSubtitleVerticalAlign.BOTTOM,
        defaultHorizontal: SmbSubtitleHorizontalAlign = SmbSubtitleHorizontalAlign.CENTER,
    ): SmbSubtitleCue? {
        val cleanText = cleanDialogueText(rawText)
        if (cleanText.isEmpty()) return null
        val (vAlign, hAlign) = extractAlignment(rawText, defaultVertical, defaultHorizontal)
        val htmlColor = htmlFontColorRegex.find(rawText)?.groupValues?.getOrNull(1)?.let(::parseHtmlColor)
        return SmbSubtitleCue(
            startMs = startMs,
            endMs = endMs,
            text = cleanText,
            verticalAlign = vAlign,
            horizontalAlign = hAlign,
            primaryColorArgb = htmlColor,
            isBold = htmlBoldOpenRegex.containsMatchIn(rawText),
            isItalic = htmlItalicOpenRegex.containsMatchIn(rawText),
            isUnderline = htmlUnderlineOpenRegex.containsMatchIn(rawText),
            isStrikeOut = htmlStrikeOpenRegex.containsMatchIn(rawText),
        )
    }

    private data class AssStyleInfo(
        val verticalAlign: SmbSubtitleVerticalAlign = SmbSubtitleVerticalAlign.BOTTOM,
        val horizontalAlign: SmbSubtitleHorizontalAlign = SmbSubtitleHorizontalAlign.CENTER,
        val primaryColorArgb: Int? = null,
        val outlineColorArgb: Int? = null,
        val isBold: Boolean = false,
        val isItalic: Boolean = false,
        val isUnderline: Boolean = false,
        val isStrikeOut: Boolean = false,
        val isVerticalFont: Boolean = false,
        val rotationZDeg: Float = 0f,
        val fontSize: Float? = null,
    )

    fun parseAss(content: String): List<SmbSubtitleCue> {
        val normalized = content.replace("\r\n", "\n").replace('\r', '\n')
        var section = ""
        var playResX: Float? = null
        var playResY: Float? = null
        var styleFormat = emptyList<String>()
        val styles = mutableMapOf<String, AssStyleInfo>()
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
                "[script info]" -> {
                    when {
                        line.startsWith("PlayResX:", ignoreCase = true) -> {
                            playResX = line.substringAfter(':').trim().toFloatOrNull()?.takeIf { it > 0f }
                        }
                        line.startsWith("PlayResY:", ignoreCase = true) -> {
                            playResY = line.substringAfter(':').trim().toFloatOrNull()?.takeIf { it > 0f }
                        }
                    }
                }
                "[v4+ styles]", "[v4 styles]" -> {
                    when {
                        line.startsWith("Format:", ignoreCase = true) -> {
                            styleFormat = line.substringAfter(':').split(',').map { it.trim().lowercase() }
                        }
                        line.startsWith("Style:", ignoreCase = true) -> {
                            val parts = line.substringAfter(':').split(',')
                            val nameIdx = styleFormat.indexOf("name")
                            val fontNameIdx = styleFormat.indexOf("fontname")
                            val fontSizeIdx = styleFormat.indexOf("fontsize")
                            val alignIdx = styleFormat.indexOf("alignment")
                            val primaryIdx = styleFormat.indexOf("primarycolour")
                            val outlineIdx = styleFormat.indexOf("outlinecolour")
                            val boldIdx = styleFormat.indexOf("bold")
                            val italicIdx = styleFormat.indexOf("italic")
                            val underlineIdx = styleFormat.indexOf("underline")
                            val strikeIdx = styleFormat.indexOf("strikeout")
                            val angleIdx = styleFormat.indexOf("angle")
                            if (nameIdx >= 0 && nameIdx < parts.size) {
                                val styleName = parts[nameIdx].trim()
                                val fontName = if (fontNameIdx in parts.indices) parts[fontNameIdx].trim() else ""
                                val fontSize = if (fontSizeIdx in parts.indices) parts[fontSizeIdx].trim().toFloatOrNull() else null
                                val alignCode = if (alignIdx in parts.indices) parts[alignIdx].trim().toIntOrNull() else null
                                val isLegacySsa = section == "[v4 styles]"
                                val (vAlign, hAlign) = alignCode?.let {
                                    if (isLegacySsa) ssaLegacyAlignmentToGrid(it) else assAlignmentToGrid(it)
                                } ?: (SmbSubtitleVerticalAlign.BOTTOM to SmbSubtitleHorizontalAlign.CENTER)
                                val primaryArgb = if (primaryIdx in parts.indices) parseAssColor(parts[primaryIdx].trim()) else null
                                val outlineArgb = if (outlineIdx in parts.indices) parseAssColor(parts[outlineIdx].trim()) else null
                                val boldFlag = if (boldIdx in parts.indices) parseAssBool(parts[boldIdx].trim()) else false
                                val italicFlag = if (italicIdx in parts.indices) parseAssBool(parts[italicIdx].trim()) else false
                                val underlineFlag = if (underlineIdx in parts.indices) parseAssBool(parts[underlineIdx].trim()) else false
                                val strikeFlag = if (strikeIdx in parts.indices) parseAssBool(parts[strikeIdx].trim()) else false
                                val angle = if (angleIdx in parts.indices) parts[angleIdx].trim().toFloatOrNull() ?: 0f else 0f
                                if (styleName.isNotEmpty()) {
                                    styles[styleName] = AssStyleInfo(
                                        verticalAlign = vAlign,
                                        horizontalAlign = hAlign,
                                        primaryColorArgb = primaryArgb,
                                        outlineColorArgb = outlineArgb,
                                        isBold = boldFlag,
                                        isItalic = italicFlag,
                                        isUnderline = underlineFlag,
                                        isStrikeOut = strikeFlag,
                                        isVerticalFont = fontName.startsWith('@'),
                                        rotationZDeg = angle,
                                        fontSize = fontSize,
                                    )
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
                            val cleanText = cleanDialogueText(rawText)
                            if (cleanText.isEmpty()) continue

                            val styleInfo = if (styleIdx >= 0 && styleIdx < fields.size) {
                                styles[fields[styleIdx].trim()]
                            } else {
                                null
                            }
                            val baseFontSize = styles["Default"]?.fontSize ?: styleInfo?.fontSize

                            var vAlign = styleInfo?.verticalAlign ?: SmbSubtitleVerticalAlign.BOTTOM
                            var hAlign = styleInfo?.horizontalAlign ?: SmbSubtitleHorizontalAlign.CENTER
                            var primaryArgb = styleInfo?.primaryColorArgb
                            var outlineArgb = styleInfo?.outlineColorArgb
                            var isBold = styleInfo?.isBold ?: false
                            var isItalic = styleInfo?.isItalic ?: false
                            var isUnderline = styleInfo?.isUnderline ?: false
                            var isStrikeOut = styleInfo?.isStrikeOut ?: false
                            var isVertical = styleInfo?.isVerticalFont ?: false
                            var rotationZ = styleInfo?.rotationZDeg ?: 0f
                            var fontSize = styleInfo?.fontSize
                            var posXFraction: Float? = null
                            var posYFraction: Float? = null

                            for (blockMatch in assTagBlockRegex.findAll(rawText)) {
                                val tags = blockMatch.groupValues[1]
                                assAlignRegex.find(tags)?.groupValues?.getOrNull(1)?.toIntOrNull()?.let { code ->
                                    val grid = assAlignmentToGrid(code)
                                    vAlign = grid.first
                                    hAlign = grid.second
                                }
                                assLegacyAlignRegex.find(tags)?.groupValues?.getOrNull(1)?.toIntOrNull()?.let { code ->
                                    val grid = ssaLegacyAlignmentToGrid(code)
                                    vAlign = grid.first
                                    hAlign = grid.second
                                }
                                assFontNameRegex.find(tags)?.groupValues?.getOrNull(1)?.trim()?.let { fontName ->
                                    if (fontName.isNotEmpty()) {
                                        isVertical = fontName.startsWith('@')
                                    }
                                }
                                assFontSizeRegex.find(tags)?.groupValues?.getOrNull(1)?.toFloatOrNull()?.let { fs ->
                                    if (fs > 0f) fontSize = fs
                                }
                                assBoldRegex.find(tags)?.groupValues?.getOrNull(1)?.toIntOrNull()?.let { b ->
                                    isBold = b == 1 || b >= 600
                                }
                                assItalicRegex.find(tags)?.groupValues?.getOrNull(1)?.toIntOrNull()?.let { i ->
                                    isItalic = i == 1
                                }
                                assUnderlineRegex.find(tags)?.groupValues?.getOrNull(1)?.toIntOrNull()?.let { u ->
                                    isUnderline = u == 1
                                }
                                assStrikeOutRegex.find(tags)?.groupValues?.getOrNull(1)?.toIntOrNull()?.let { s ->
                                    isStrikeOut = s == 1
                                }
                                assPrimaryColorRegex.findAll(tags).lastOrNull()?.groupValues?.getOrNull(1)?.let { c ->
                                    parseAssColor(c)?.let { primaryArgb = it }
                                }
                                assOutlineColorRegex.findAll(tags).lastOrNull()?.groupValues?.getOrNull(1)?.let { c ->
                                    parseAssColor(c)?.let { outlineArgb = it }
                                }
                                assRotateZRegex.findAll(tags).lastOrNull()?.groupValues?.getOrNull(1)?.toFloatOrNull()?.let { angle ->
                                    rotationZ = angle
                                }
                                assPosRegex.find(tags)?.let { posMatch ->
                                    val x = posMatch.groupValues[1].toFloatOrNull()
                                    val y = posMatch.groupValues[2].toFloatOrNull()
                                    val resX = playResX
                                    val resY = playResY
                                    if (x != null && y != null && resX != null && resY != null && resX > 0f && resY > 0f) {
                                        posXFraction = (x / resX).coerceIn(0f, 1f)
                                        posYFraction = (y / resY).coerceIn(0f, 1f)
                                    }
                                }
                            }

                            // Standard ASS/libass vertical idiom: @FontName paired with \frz-90 / \frz270
                            // means upright characters stacked top-to-bottom, columns right-to-left.
                            val normalizedAngle = ((rotationZ % 360f) + 360f) % 360f
                            val effectiveRotationZ = if (isVertical && abs(normalizedAngle - 270f) < 1f) {
                                0f
                            } else {
                                rotationZ
                            }
                            val fontScale = if (fontSize != null && baseFontSize != null && baseFontSize > 0f) {
                                (fontSize / baseFontSize).coerceIn(0.65f, 1.8f)
                            } else {
                                1f
                            }

                            cues.add(
                                SmbSubtitleCue(
                                    startMs = startMs,
                                    endMs = endMs,
                                    text = cleanText,
                                    verticalAlign = vAlign,
                                    horizontalAlign = hAlign,
                                    primaryColorArgb = primaryArgb,
                                    outlineColorArgb = outlineArgb,
                                    isBold = isBold,
                                    isItalic = isItalic,
                                    isUnderline = isUnderline,
                                    isStrikeOut = isStrikeOut,
                                    isVertical = isVertical,
                                    rotationZDeg = effectiveRotationZ,
                                    fontScale = fontScale,
                                    posXFraction = posXFraction,
                                    posYFraction = posYFraction,
                                ),
                            )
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

    private fun parseAssBool(raw: String): Boolean {
        val value = raw.toIntOrNull() ?: return false
        return value != 0
    }

    private fun parseAssColor(raw: String): Int? {
        val hex = raw.removePrefix("&H").removePrefix("&h").removeSuffix("&").trim()
        val value = hex.toLongOrNull(16) ?: return null
        val assAlpha = ((value shr 24) and 0xFF).toInt()
        if (assAlpha >= 0xF0) return null
        val alpha = 255 - assAlpha
        val blue = (value shr 16) and 0xFF
        val green = (value shr 8) and 0xFF
        val red = value and 0xFF
        return ((alpha.toLong() shl 24) or (red shl 16) or (green shl 8) or blue).toInt()
    }

    private fun parseHtmlColor(raw: String): Int? {
        val cleaned = raw.trim().removePrefix("#")
        return when (cleaned.length) {
            6 -> cleaned.toLongOrNull(16)?.let { (0xFF000000L or it).toInt() }
            else -> when (cleaned.lowercase()) {
                "white" -> 0xFFFFFFFF.toInt()
                "black" -> 0xFF000000.toInt()
                "red" -> 0xFFFF0000.toInt()
                "green" -> 0xFF008000.toInt()
                "blue" -> 0xFF0000FF.toInt()
                "yellow" -> 0xFFFFFF00.toInt()
                "cyan", "aqua" -> 0xFF00FFFF.toInt()
                "magenta", "fuchsia" -> 0xFFFF00FF.toInt()
                else -> null
            }
        }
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

    private fun extractAlignment(
        rawText: String,
        fallbackVertical: SmbSubtitleVerticalAlign,
        fallbackHorizontal: SmbSubtitleHorizontalAlign,
    ): Pair<SmbSubtitleVerticalAlign, SmbSubtitleHorizontalAlign> {
        val anCode = assAlignRegex.find(rawText)?.groupValues?.getOrNull(1)?.toIntOrNull()
        if (anCode != null) return assAlignmentToGrid(anCode)
        val aCode = assLegacyAlignRegex.find(rawText)?.groupValues?.getOrNull(1)?.toIntOrNull()
        if (aCode != null) return ssaLegacyAlignmentToGrid(aCode)
        return fallbackVertical to fallbackHorizontal
    }

    private fun assAlignmentToGrid(code: Int): Pair<SmbSubtitleVerticalAlign, SmbSubtitleHorizontalAlign> {
        val vertical = when (code) {
            7, 8, 9 -> SmbSubtitleVerticalAlign.TOP
            4, 5, 6 -> SmbSubtitleVerticalAlign.MIDDLE
            else -> SmbSubtitleVerticalAlign.BOTTOM
        }
        val horizontal = when (code) {
            1, 4, 7 -> SmbSubtitleHorizontalAlign.LEFT
            3, 6, 9 -> SmbSubtitleHorizontalAlign.RIGHT
            else -> SmbSubtitleHorizontalAlign.CENTER
        }
        return vertical to horizontal
    }

    private fun ssaLegacyAlignmentToGrid(code: Int): Pair<SmbSubtitleVerticalAlign, SmbSubtitleHorizontalAlign> {
        val vertical = when (code) {
            5, 6, 7 -> SmbSubtitleVerticalAlign.TOP
            9, 10, 11 -> SmbSubtitleVerticalAlign.MIDDLE
            else -> SmbSubtitleVerticalAlign.BOTTOM
        }
        val horizontal = when (code) {
            1, 5, 9 -> SmbSubtitleHorizontalAlign.LEFT
            3, 7, 11 -> SmbSubtitleHorizontalAlign.RIGHT
            else -> SmbSubtitleHorizontalAlign.CENTER
        }
        return vertical to horizontal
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
