package com.beeregg2001.komorebi.ui.video.smb

enum class SmbTitleMode(val key: String, val label: String) {
    FRIENDLY("FRIENDLY", "フレンドリー表示（標準）"),
    RAW("RAW", "ファイル名そのまま");

    companion object {
        fun fromKey(key: String?): SmbTitleMode =
            entries.firstOrNull { it.key == key } ?: FRIENDLY
    }
}

object SmbTitleFormatter {
    private val seasonEpisodeRegex = Regex("""(?i)(?:^|[\s._-])S(\d{1,2})E(\d{1,3})(?=$|[\s._\-\[\(])""")
    private val specialTagRegex = Regex("""(?i)(?:^|[\s._-])((?:OVA|OAD|SP)\s*\d{1,3})(?=$|[\s._\-\[\(])""")
    private val cjkEpisodeRegex = Regex("""(?:^|[\s._-])第(\d{1,3})[話话集]""")
    private val dashEpisodeRegex = Regex("""\s+-\s+(\d{1,3})(?:v\d+)?(?=$|[\s._\-\[\(])""")
    private val bracketEpisodeRegex = Regex("""\[(\d{1,3})(?:v\d+)?\]""")
    private val bracketTagRegex = Regex("""\[[^\]]*\]|\([^)]*\)""")
    private val digitsOnlyEpisodeRegex = Regex("""\d{1,3}""")
    private val whitespaceRegex = Regex("""\s+""")
    private val underscoreRegex = Regex("""[_]+""")
    private val ignoredNumbers = setOf(264, 265, 480, 720, 1080, 2160)

    fun formatTitle(fileName: String, mode: SmbTitleMode = SmbTitleMode.FRIENDLY, path: String = ""): String {
        if (mode == SmbTitleMode.RAW) return fileName
        val stem = fileName.substringBeforeLast('.').trim()
        if (stem.isEmpty()) return fileName

        if (stem.matches(digitsOnlyEpisodeRegex)) {
            val parent = path.substringBeforeLast('/', "").substringAfterLast('/')
            if (parent.isNotEmpty()) {
                val title = java.net.URLDecoder.decode(parent.replace("+", "%2B"), "UTF-8")
                return "$title 第${stem.toInt()}話"
            }
        }

        seasonEpisodeRegex.find(stem)?.let { match ->
            val season = match.groupValues[1].toIntOrNull()
            val episode = match.groupValues[2].toIntOrNull()
            val prefix = cleanTitlePart(stem.substring(0, match.range.first))
            if (season != null && episode != null) {
                val epLabel = "第${season}期 第${episode}話"
                return if (prefix.isNotEmpty()) "$prefix $epLabel" else epLabel
            }
        }

        specialTagRegex.find(stem)?.let { match ->
            val tag = match.groupValues[1].replace(whitespaceRegex, "").uppercase()
            val prefix = cleanTitlePart(stem.substring(0, match.range.first))
            return if (prefix.isNotEmpty()) "$prefix $tag" else tag
        }

        cjkEpisodeRegex.find(stem)?.let { match ->
            val episode = match.groupValues[1].toIntOrNull()
            val prefix = cleanTitlePart(stem.substring(0, match.range.first))
            if (episode != null) {
                return if (prefix.isNotEmpty()) "$prefix 第${episode}話" else "第${episode}話"
            }
        }

        dashEpisodeRegex.find(stem)?.let { match ->
            val episode = match.groupValues[1].toIntOrNull()
            if (episode != null && episode !in ignoredNumbers && episode !in 1900..2099) {
                val prefix = cleanTitlePart(stem.substring(0, match.range.first))
                return if (prefix.isNotEmpty()) "$prefix 第${episode}話" else "第${episode}話"
            }
        }

        bracketEpisodeRegex.findAll(stem)
            .firstOrNull { m ->
                val ep = m.groupValues[1].toIntOrNull()
                ep != null && ep !in ignoredNumbers && ep !in 1900..2099
            }
            ?.let { match ->
                val episode = match.groupValues[1].toInt()
                val prefix = cleanTitlePart(stem.replace(match.value, " "))
                return if (prefix.isNotEmpty()) "$prefix 第${episode}話" else "第${episode}話"
            }

        return cleanTitlePart(stem).ifEmpty { stem }
    }

    private fun cleanTitlePart(raw: String): String {
        val withoutBrackets = raw.replace(bracketTagRegex, " ")
        val candidate = if (withoutBrackets.isBlank()) raw else withoutBrackets
        return candidate
            .replace(underscoreRegex, " ")
            .replace(whitespaceRegex, " ")
            .trim()
            .trimEnd('-', '.', '・', ':')
            .trim()
    }
}
