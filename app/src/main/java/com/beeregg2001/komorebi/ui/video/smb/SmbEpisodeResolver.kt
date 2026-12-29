package com.beeregg2001.komorebi.ui.video.smb

import com.beeregg2001.komorebi.data.smb.SmbItem
import java.text.Normalizer

data class SmbParsedEpisode(
    val seriesKey: String,
    val season: Int?,
    val episode: Double?,
    val isSpecial: Boolean = false,
)

object SmbEpisodeResolver {
    private val videoExtensions = setOf(
        "3g2", "3gp", "3gp2", "3gpp", "amv", "asf", "avi", "divx", "drc", "dv",
        "f4v", "flv", "gvi", "gxf", "ismv", "iso", "m1v", "m2v", "m2t", "m2ts",
        "m4v", "mkv", "mov", "mp2", "mp2v", "mp4", "mp4v", "mpe", "mpeg", "mpeg1",
        "mpeg2", "mpeg4", "mpg", "mpv2", "mts", "mtv", "mxf", "mxg", "nsv", "nuv",
        "ogg", "ogm", "ogv", "ogx", "ps", "rec", "rm", "rmvb", "rpl", "thp", "tod",
        "ts", "tts", "txd", "vob", "vro", "webm", "wm", "wmv", "wtv", "xesc",
    )

    private val seasonEpisodeRegex =
        Regex("""(?i)(?:^|[\s._-])S(\d{1,2})\s*E(\d{1,3}(?:\.\d+)?)(?:v\d+)?(?=$|[\s._\-\[\(])""")
    private val epPrefixRegex =
        Regex("""(?i)(?:^|[\s._-])(?:EP|E)\.?\s*(\d{1,3}(?:\.\d+)?)(?:v\d+)?(?=$|[\s._\-\[\(])""")
    private val cjkEpisodeRegex =
        Regex("""(?:第\s*|(?:^|[\s._\-\[\(]))(\d{1,3}(?:\.\d+)?)\s*[話话集](?:v\d+)?(?=$|[\s._\-\]\)\p{L}\p{N}]*)""")
    private val specialTagRegex =
        Regex("""(?i)(?:^|[\s._-])(OVA|OAD|SP|NCOP|NCED)\s*(\d{0,3})(?:v\d+)?(?=$|[\s._\-\[\(])""")
    private val dashEpisodeRegex =
        Regex("""\s+-\s+(\d{1,3}(?:\.\d+)?)(?:v\d+)?(?=$|[\s._\-\[\(])""")
    private val bracketEpisodeRegex =
        Regex("""[\[\(](\d{1,3}(?:\.\d+)?)(?:v\d+)?[\]\)]""")
    private val trailingNumberRegex =
        Regex("""(?:^|[\s._-])(\d{1,3}(?:\.\d+)?)(?:v\d+)?(?=$|[\s._\-\[\(])""")

    private val bracketTagRegex = Regex("""\[[^\]]*\]|\([^)]*\)""")
    private val ignoredNumbers = setOf(264, 265, 480, 720, 1080, 2160)
    private val naturalChunkRegex = Regex("""([0-9]+|[^0-9]+)""")

    private val seasonFolderRegex = Regex(
        """(?i)^(?:\[[^\]]*\]\s*)*(?:S(\d{1,2})|Season[\s._-]*(\d{1,2})|第\s*(\d{1,2})\s*[季期部]|(\d{1,2})\s*期)(?:\s*[-_.\s].*|\s*\[.*\])?$"""
    )

    fun seasonNumberFromFolderName(folderName: String): Int? {
        val normalized = Normalizer.normalize(folderName.trim(), Normalizer.Form.NFKC)
        val match = seasonFolderRegex.matchEntire(normalized) ?: return null
        return match.groupValues.drop(1).firstOrNull { it.isNotEmpty() }?.toIntOrNull()
    }

    fun isVideoFile(item: SmbItem): Boolean {
        if (item.isDirectory) return false
        val ext = item.name.substringAfterLast('.', "").lowercase()
        return ext in videoExtensions
    }

    fun parseEpisode(fileName: String): SmbParsedEpisode {
        val rawStem = fileName.substringBeforeLast('.').trim()
        if (rawStem.isEmpty()) {
            return SmbParsedEpisode(seriesKey = "", season = null, episode = null)
        }
        val stem = Normalizer.normalize(rawStem, Normalizer.Form.NFKC)

        seasonEpisodeRegex.find(stem)?.let { match ->
            val season = match.groupValues[1].toIntOrNull()
            val episode = match.groupValues[2].toDoubleOrNull()
            if (season != null && episode != null) {
                return SmbParsedEpisode(
                    seriesKey = normalizeSeriesKey(stem.substring(0, match.range.first)),
                    season = season,
                    episode = episode,
                )
            }
        }

        specialTagRegex.find(stem)?.let { match ->
            val num = match.groupValues[2].toDoubleOrNull() ?: 1.0
            return SmbParsedEpisode(
                seriesKey = normalizeSeriesKey(stem.substring(0, match.range.first)),
                season = null,
                episode = num,
                isSpecial = true,
            )
        }

        epPrefixRegex.find(stem)?.let { match ->
            val episode = match.groupValues[1].toDoubleOrNull()
            if (episode != null && isValidEpisodeNumber(episode)) {
                return SmbParsedEpisode(
                    seriesKey = normalizeSeriesKey(stem.substring(0, match.range.first)),
                    season = null,
                    episode = episode,
                )
            }
        }

        cjkEpisodeRegex.find(stem)?.let { match ->
            val episode = match.groupValues[1].toDoubleOrNull()
            if (episode != null && isValidEpisodeNumber(episode)) {
                return SmbParsedEpisode(
                    seriesKey = normalizeSeriesKey(stem.substring(0, match.range.first)),
                    season = null,
                    episode = episode,
                )
            }
        }

        dashEpisodeRegex.find(stem)?.let { match ->
            val episode = match.groupValues[1].toDoubleOrNull()
            if (episode != null && isValidEpisodeNumber(episode)) {
                return SmbParsedEpisode(
                    seriesKey = normalizeSeriesKey(stem.substring(0, match.range.first)),
                    season = null,
                    episode = episode,
                )
            }
        }

        bracketEpisodeRegex.findAll(stem)
            .firstOrNull { m ->
                val ep = m.groupValues[1].toDoubleOrNull()
                ep != null && isValidEpisodeNumber(ep)
            }
            ?.let { match ->
                val episode = match.groupValues[1].toDouble()
                val withoutMatch = stem.removeRange(match.range)
                return SmbParsedEpisode(
                    seriesKey = normalizeSeriesKey(withoutMatch),
                    season = null,
                    episode = episode,
                )
            }

        trailingNumberRegex.findAll(stem)
            .lastOrNull { m ->
                val ep = m.groupValues[1].toDoubleOrNull()
                ep != null && isValidEpisodeNumber(ep)
            }
            ?.let { match ->
                val episode = match.groupValues[1].toDouble()
                return SmbParsedEpisode(
                    seriesKey = normalizeSeriesKey(stem.substring(0, match.range.first)),
                    season = null,
                    episode = episode,
                )
            }

        return SmbParsedEpisode(
            seriesKey = normalizeSeriesKey(stem),
            season = null,
            episode = null,
        )
    }

    /**
     * ディレクトリ内のアイテムを「ディレクトリ優先 → シリーズグループ → 話数自然順」で並べ替えます。
     */
    fun sortByEpisode(items: List<SmbItem>, ascending: Boolean = true): List<SmbItem> {
        val parsedByPath = items.associate { it.path to parseEpisode(it.name) }
        val comparator = Comparator<SmbItem> { a, b ->
            if (a.isDirectory && !b.isDirectory) return@Comparator -1
            if (!a.isDirectory && b.isDirectory) return@Comparator 1
            if (a.isDirectory && b.isDirectory) {
                val dirCmp = compareNatural(a.name, b.name)
                return@Comparator if (ascending) dirCmp else -dirCmp
            }

            val pa = parsedByPath[a.path] ?: parseEpisode(a.name)
            val pb = parsedByPath[b.path] ?: parseEpisode(b.name)

            val cmp = compareParsedFiles(a, pa, b, pb)
            if (ascending) cmp else -cmp
        }
        return items.sortedWith(comparator)
    }

    /**
     * 同一フォルダ内の動画一覧から、現在再生中のアイテムの「次の話数」を解決します。
     */
    fun findNextEpisode(current: SmbItem, folderItems: List<SmbItem>): SmbItem? {
        val videos = folderItems.filter(::isVideoFile)
        if (videos.isEmpty()) return null

        val currentParsed = parseEpisode(current.name)
        val sortedVideos = sortByEpisode(videos, ascending = true)
        val currentIndex = sortedVideos.indexOfFirst { it.path == current.path }
        if (currentIndex < 0) return null

        val currentEpisode = currentParsed.episode ?: return null
        val candidates = sortedVideos.drop(currentIndex + 1)

        return candidates.firstOrNull { candidate ->
            val candidateParsed = parseEpisode(candidate.name)
            val candidateEpisode = candidateParsed.episode ?: return@firstOrNull false
            if (candidateParsed.seriesKey != currentParsed.seriesKey) return@firstOrNull false
            if (candidateParsed.isSpecial != currentParsed.isSpecial) return@firstOrNull false

            val currentSeason = currentParsed.season ?: 1
            val candidateSeason = candidateParsed.season ?: 1
            when {
                candidateSeason > currentSeason -> true
                candidateSeason < currentSeason -> false
                else -> candidateEpisode > currentEpisode
            }
        }
    }

    private fun compareParsedFiles(
        a: SmbItem,
        pa: SmbParsedEpisode,
        b: SmbItem,
        pb: SmbParsedEpisode,
    ): Int {
        // シリーズキーが異なる場合はシリーズキーの自然順でグループ化
        // 空文字 (タイトルなし・話数のみ) も一貫して "" として比較しないと TimSort の推移律に違反する
        val seriesCmp = compareNatural(pa.seriesKey, pb.seriesKey)
        if (seriesCmp != 0) {
            return seriesCmp
        }

        // 通常話数を特典(OVA/SP等)より前に配置
        if (pa.isSpecial != pb.isSpecial) {
            return if (pa.isSpecial) 1 else -1
        }

        // 両方に話数がある場合は (season, episode) 順
        if (pa.episode != null && pb.episode != null) {
            val seasonA = pa.season ?: 1
            val seasonB = pb.season ?: 1
            if (seasonA != seasonB) return seasonA.compareTo(seasonB)
            val epCmp = pa.episode.compareTo(pb.episode)
            if (epCmp != 0) return epCmp
        } else if (pa.episode != null || pb.episode != null) {
            // 話数があるものを先に
            return if (pa.episode != null) -1 else 1
        }

        return compareNatural(a.name, b.name)
    }

    internal fun compareNatural(a: String, b: String): Int {
        val na = Normalizer.normalize(a, Normalizer.Form.NFKC)
        val nb = Normalizer.normalize(b, Normalizer.Form.NFKC)
        val chunksA = naturalChunkRegex.findAll(na).map { it.value }.toList()
        val chunksB = naturalChunkRegex.findAll(nb).map { it.value }.toList()
        val count = minOf(chunksA.size, chunksB.size)
        for (i in 0 until count) {
            val ca = chunksA[i]
            val cb = chunksB[i]
            val isNumA = ca[0] in '0'..'9'
            val isNumB = cb[0] in '0'..'9'
            val cmp = if (isNumA && isNumB) {
                val trimmedA = ca.trimStart('0').ifEmpty { "0" }
                val trimmedB = cb.trimStart('0').ifEmpty { "0" }
                if (trimmedA.length != trimmedB.length) {
                    trimmedA.length.compareTo(trimmedB.length)
                } else {
                    val valCmp = trimmedA.compareTo(trimmedB)
                    if (valCmp != 0) valCmp else ca.length.compareTo(cb.length)
                }
            } else {
                ca.compareTo(cb, ignoreCase = true)
            }
            if (cmp != 0) return cmp
        }
        return chunksA.size.compareTo(chunksB.size)
    }

    private fun isValidEpisodeNumber(value: Double): Boolean {
        if (value < 0.0) return false
        val intPart = value.toInt()
        if (value == intPart.toDouble() && (intPart in ignoredNumbers || intPart in 1900..2099)) {
            return false
        }
        return true
    }

    private fun normalizeSeriesKey(raw: String): String {
        val withoutBrackets = raw.replace(bracketTagRegex, " ")
        return withoutBrackets
            .replace(Regex("""[_\s.・:\-]+"""), " ")
            .trim()
            .lowercase()
    }
}
