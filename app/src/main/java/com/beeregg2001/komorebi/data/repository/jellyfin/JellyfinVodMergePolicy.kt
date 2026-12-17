package com.beeregg2001.komorebi.data.repository.jellyfin

import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinVodItem
import com.beeregg2001.komorebi.data.model.RecordedProgram
import com.beeregg2001.komorebi.util.TitleNormalizer
import java.text.Normalizer
import kotlin.math.abs

/**
 * Pure, deterministic deduplication policy between Jellyfin VOD items and HonomiTV [RecordedProgram]s.
 *
 * When Jellyfin indexes HonomiTV's recorded folder, HonomiTV [RecordedProgram] takes priority so
 * CM skip, ARIB captions, tiled thumbnails, and jikkyo are preserved.
 */
object JellyfinVodMergePolicy {

    const val DURATION_TOLERANCE_SECONDS = 15.0
    private const val MIN_FILENAME_STEM_LENGTH = 4

    private val BROADCAST_TAG_REGEX = Regex("\\[.*?]|\\(.*?\\)|（.*?）|<.*?>|［.*?］|【.*?】")
    private val NON_ALNUM_JP_REGEX = Regex("[^a-z0-9\\u3040-\\u309f\\u30a0-\\u30ff\\u4e00-\\u9fff]")
    private val EPISODE_NUMBER_REGEX = Regex(
        "(?:第\\s*(\\d+)\\s*[話回夜弾週巻部期章幕局戦]|[#＃]\\s*(\\d+)|(?:ep|episode)\\.?\\s*(\\d+))",
        RegexOption.IGNORE_CASE,
    )
    private val PURE_NUMBER_REGEX = Regex("^\\s*(\\d+)\\s*$")

    private data class RecordedFingerprint(
        val normalizedPath: String,
        val filenameStem: String,
        val groupingKey: String,
        val normalizedFullTitle: String,
        val normalizedSeriesTitle: String,
        val normalizedSubtitle: String,
        val episodeNumber: Int?,
        val durationSeconds: Double,
    )

    fun filterDuplicateJellyfinItems(
        jellyfinItems: List<JellyfinVodItem>,
        recordedPrograms: List<RecordedProgram>,
    ): List<JellyfinVodItem> {
        if (jellyfinItems.isEmpty() || recordedPrograms.isEmpty()) return jellyfinItems

        val fingerprints = recordedPrograms.map(::toFingerprint)
        val pathSet = fingerprints.mapNotNull { it.normalizedPath.takeIf(String::isNotEmpty) }.toHashSet()
        val stemSet = fingerprints.mapNotNull {
            it.filenameStem.takeIf { stem -> stem.length >= MIN_FILENAME_STEM_LENGTH }
        }.toHashSet()

        return jellyfinItems.filterNot { item ->
            isDuplicate(item, fingerprints, pathSet, stemSet)
        }
    }

    private fun isDuplicate(
        item: JellyfinVodItem,
        fingerprints: List<RecordedFingerprint>,
        pathSet: Set<String>,
        stemSet: Set<String>,
    ): Boolean {
        val jfPath = normalizePath(item.path)
        if (jfPath.isNotEmpty() && jfPath in pathSet) return true

        val jfStem = extractFilenameStem(item.path)
        if (jfStem.length >= MIN_FILENAME_STEM_LENGTH && jfStem in stemSet) return true

        if (item.path.isNullOrBlank()) {
            val nameAsStem = normalizeStem(item.name)
            if (nameAsStem.length >= MIN_FILENAME_STEM_LENGTH && nameAsStem in stemSet) return true
        }

        val jfDurationSec = item.durationMs / 1000.0
        if (jfDurationSec <= 0.0) return false

        val jfNormalizedName = normalizeTitle(item.name)
        val jfGroupingKey = TitleNormalizer.getGroupingKey(item.name).lowercase()
        val jfSeriesName = item.seriesName?.let(::normalizeTitle).orEmpty()
        val jfSeriesGroupingKey = item.seriesName?.let { TitleNormalizer.getGroupingKey(it).lowercase() }.orEmpty()
        val jfCombinedTitle = if (jfSeriesName.isNotEmpty() && jfNormalizedName.isNotEmpty()) {
            normalizeTitle("${item.seriesName} ${item.name}")
        } else {
            ""
        }
        val jfEpisode = item.indexNumber ?: extractEpisodeNumber(item.name)

        return fingerprints.any { rec ->
            if (rec.durationSeconds <= 0.0) return@any false
            if (abs(jfDurationSec - rec.durationSeconds) > DURATION_TOLERANCE_SECONDS) return@any false

            // Never merge distinct episodes of the same series.
            if (jfEpisode != null && rec.episodeNumber != null && jfEpisode != rec.episodeNumber) {
                return@any false
            }

            // If Jellyfin item is an episode with a number, require either a matching recorded episode
            // number or an explicit episode/subtitle title match.
            if (item.isEpisode && jfEpisode != null && rec.episodeNumber == null) {
                val subtitleMatch = jfNormalizedName.isNotEmpty() && (
                    jfNormalizedName == rec.normalizedSubtitle ||
                        jfNormalizedName == rec.normalizedFullTitle ||
                        (jfCombinedTitle.isNotEmpty() && jfCombinedTitle == rec.normalizedFullTitle)
                    )
                return@any subtitleMatch
            }

            val fullTitleMatch = jfNormalizedName.isNotEmpty() && (
                jfNormalizedName == rec.normalizedFullTitle ||
                    (jfCombinedTitle.isNotEmpty() && jfCombinedTitle == rec.normalizedFullTitle)
                )
            if (fullTitleMatch) return@any true

            val groupingMatch = jfGroupingKey.isNotEmpty() &&
                rec.groupingKey.isNotEmpty() &&
                jfGroupingKey == rec.groupingKey
            if (groupingMatch && (!item.isEpisode || jfEpisode == rec.episodeNumber)) {
                return@any true
            }

            val seriesMatch = jfSeriesName.isNotEmpty() && (
                jfSeriesName == rec.normalizedSeriesTitle ||
                    (jfSeriesGroupingKey.isNotEmpty() && jfSeriesGroupingKey == rec.groupingKey)
                )
            if (seriesMatch && jfEpisode != null && jfEpisode == rec.episodeNumber) {
                return@any true
            }

            false
        }
    }

    private fun toFingerprint(program: RecordedProgram): RecordedFingerprint {
        val rawPath = program.recordedVideo.filePath
        val durationSec = if (program.duration > 0.0) program.duration else program.recordedVideo.duration
        val epFromField = program.episodeNumber?.let { raw ->
            extractEpisodeNumber(raw) ?: PURE_NUMBER_REGEX.find(raw)?.groupValues?.getOrNull(1)?.toIntOrNull()
        }
        val epNumber = epFromField ?: extractEpisodeNumber(program.title)

        return RecordedFingerprint(
            normalizedPath = normalizePath(rawPath),
            filenameStem = extractFilenameStem(rawPath),
            groupingKey = TitleNormalizer.getGroupingKey(program.title).lowercase(),
            normalizedFullTitle = normalizeTitle(program.title),
            normalizedSeriesTitle = program.seriesName?.let(::normalizeTitle).orEmpty(),
            normalizedSubtitle = program.subtitle?.let(::normalizeTitle).orEmpty(),
            episodeNumber = epNumber,
            durationSeconds = durationSec,
        )
    }

    internal fun normalizePath(path: String?): String {
        if (path.isNullOrBlank()) return ""
        return Normalizer.normalize(path.trim().replace('\\', '/'), Normalizer.Form.NFKC)
            .lowercase()
    }

    internal fun extractFilenameStem(path: String?): String {
        if (path.isNullOrBlank()) return ""
        val normalized = path.trim().replace('\\', '/')
        val fileName = normalized.substringAfterLast('/')
        val dotIndex = fileName.lastIndexOf('.')
        val stem = if (dotIndex > 0) fileName.substring(0, dotIndex) else fileName
        return normalizeStem(stem)
    }

    private fun normalizeStem(raw: String?): String {
        if (raw.isNullOrBlank()) return ""
        return Normalizer.normalize(raw.trim(), Normalizer.Form.NFKC).lowercase()
    }

    internal fun normalizeTitle(raw: String?): String {
        if (raw.isNullOrBlank()) return ""
        val nfkc = Normalizer.normalize(raw, Normalizer.Form.NFKC)
        val strippedTags = BROADCAST_TAG_REGEX.replace(nfkc, "")
        return NON_ALNUM_JP_REGEX.replace(strippedTags.lowercase(), "")
    }

    internal fun extractEpisodeNumber(raw: String?): Int? {
        if (raw.isNullOrBlank()) return null
        val nfkc = Normalizer.normalize(raw, Normalizer.Form.NFKC)
        val match = EPISODE_NUMBER_REGEX.find(nfkc) ?: return null
        return match.groupValues.drop(1).firstOrNull { it.isNotEmpty() }?.toIntOrNull()
    }
}
