package com.beeregg2001.komorebi.ui.video.smb.subtitle

import com.beeregg2001.komorebi.ui.video.smb.SmbItem

data class EpisodeKey(
    val season: Int?,
    val episode: Int,
)

object SmbSubtitleMatcher {
    private val seasonEpisodeRegex = Regex("""(?i)\bS(\d{1,2})E(\d{1,3})\b""")
    private val epPrefixRegex = Regex("""(?i)\bEP?(\d{1,3})\b""")
    private val cjkEpisodeRegex = Regex("""第(\d{1,3})[話话集]""")
    private val bracketEpisodeRegex = Regex("""\[(\d{1,3})(?:v\d+)?\]""")
    private val separatorEpisodeRegex = Regex("""(?:^|[\s._-])(\d{1,3})(?:v\d+)?(?=$|[\s._\-\[\(])""")
    private val bracketedTagRegex = Regex("""\[[^\]]*\]|\([^)]*\)""")
    private val technicalTokenSet = setOf(
        "1080p", "720p", "480p", "2160p", "4k", "hevc", "h265", "x265", "h264", "x264",
        "avc", "av1", "10bit", "8bit", "ma10p", "hi10p", "bdrip", "webrip", "web", "dl",
        "flac", "aac", "ac3", "dts", "opus", "mkv", "mp4", "ts", "m2ts",
        "sc", "tc", "chs", "cht", "jp", "jpn", "ja", "en", "eng", "zh", "chi", "zho",
        "ass", "ssa", "srt", "v2", "v3",
    )
    private val ignoredNumbers = setOf(264, 265, 480, 720, 1080, 2160)

    fun extractEpisodeKey(fileName: String): EpisodeKey? {
        val stem = fileName.substringBeforeLast('.')
        seasonEpisodeRegex.find(stem)?.let { m ->
            return EpisodeKey(m.groupValues[1].toIntOrNull(), m.groupValues[2].toInt())
        }
        cjkEpisodeRegex.find(stem)?.let { m ->
            return EpisodeKey(null, m.groupValues[1].toInt())
        }
        epPrefixRegex.find(stem)?.let { m ->
            val ep = m.groupValues[1].toInt()
            if (ep !in ignoredNumbers) return EpisodeKey(null, ep)
        }
        bracketEpisodeRegex.findAll(stem).forEach { m ->
            val ep = m.groupValues[1].toInt()
            if (ep !in ignoredNumbers && ep !in 1900..2099) {
                return EpisodeKey(null, ep)
            }
        }
        separatorEpisodeRegex.findAll(stem).forEach { m ->
            val ep = m.groupValues[1].toInt()
            if (ep !in ignoredNumbers && ep !in 1900..2099) {
                return EpisodeKey(null, ep)
            }
        }
        return null
    }

    fun matchScore(videoName: String, subtitleName: String): Int {
        val videoStem = videoName.substringBeforeLast('.').trim()
        val subStem = subtitleName.substringBeforeLast('.').trim()
        if (videoStem.isEmpty() || subStem.isEmpty()) return 0

        if (subStem.equals(videoStem, ignoreCase = true)) return 1000
        if (subStem.startsWith("$videoStem.", ignoreCase = true) ||
            subStem.startsWith("$videoStem ", ignoreCase = true) ||
            subStem.startsWith("${videoStem}_", ignoreCase = true) ||
            subStem.startsWith("$videoStem-", ignoreCase = true)
        ) {
            return 900
        }

        val videoEp = extractEpisodeKey(videoName)
        val subEp = extractEpisodeKey(subtitleName)
        if (videoEp != null && subEp != null) {
            if (videoEp.episode != subEp.episode) return 0
            if (videoEp.season != null && subEp.season != null && videoEp.season != subEp.season) return 0
        }

        val videoTokens = titleTokens(videoStem)
        val subTokens = titleTokens(subStem)
        if (videoTokens.isEmpty() || subTokens.isEmpty()) {
            return if (videoEp != null && subEp != null) 250 else 0
        }

        val common = videoTokens.intersect(subTokens).size
        if (common == 0) return 0
        val overlap = (common * 100) / maxOf(videoTokens.size, subTokens.size)

        return if (videoEp != null && subEp != null) {
            300 + overlap
        } else if (overlap >= 60) {
            overlap
        } else {
            0
        }
    }

    fun filterAndRank(videoName: String, items: List<SmbItem>, limit: Int = 8): List<SmbItem> {
        return items
            .filter { !it.isDirectory && SmbSubtitleParser.isSupportedSubtitleFile(it.name) }
            .mapNotNull { item ->
                val score = matchScore(videoName, item.name)
                if (score > 0) item to score else null
            }
            .sortedWith(
                compareByDescending<Pair<SmbItem, Int>> { it.second }
                    .thenBy { it.first.name.lowercase() }
            )
            .take(limit)
            .map { it.first }
    }

    private fun titleTokens(stem: String): Set<String> {
        val withoutBrackets = stem.replace(bracketedTagRegex, " ")
        val raw = if (withoutBrackets.isBlank()) stem else withoutBrackets
        return raw
            .lowercase()
            .split(Regex("""[\s._\-\[\]()【】（）]+"""))
            .map { it.trim() }
            .filter { token ->
                token.length >= 2 &&
                    token !in technicalTokenSet &&
                    !seasonEpisodeRegex.matches(token) &&
                    !token.all { it.isDigit() }
            }
            .toSet()
    }
}
