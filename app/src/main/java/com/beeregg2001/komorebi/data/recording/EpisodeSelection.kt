package com.beeregg2001.komorebi.data.recording

import com.beeregg2001.komorebi.data.model.RecordedProgram
import com.beeregg2001.komorebi.util.TitleNormalizer

fun normalizeQuickSeriesKey(value: String): String =
    value
        .trim()
        .replace(Regex("[\\s　]+"), "")
        .lowercase()

fun selectNaturalEpisodePrograms(
    currentProgram: RecordedProgram,
    candidates: List<RecordedProgram>,
    preferredChannelId: String?,
): List<RecordedProgram> {
    val uniqueCandidates = (listOf(currentProgram) + candidates).distinctBy { it.id }
    val currentEpisode = parsePrimaryEpisodeNumber(currentProgram.episodeNumber) ?: return candidates
        .distinctBy { it.id }
        .sortedByDescending { it.startTime }

    val numbered = uniqueCandidates
        .mapNotNull { candidate ->
            parsePrimaryEpisodeNumber(candidate.episodeNumber)?.let { episode -> episode to candidate }
        }
    val hasOtherNumberedCandidate = numbered.any { (_, candidate) -> candidate.id != currentProgram.id }
    if (!hasOtherNumberedCandidate && uniqueCandidates.size > 1) {
        return uniqueCandidates.sortedByDescending { it.startTime }
    }

    return numbered
        .groupBy({ it.first }, { it.second })
        .mapValues { (episode, programs) ->
            if (episode == currentEpisode) {
                programs.firstOrNull { it.id == currentProgram.id }
            } else {
                selectPreferredEpisodeRecording(programs, preferredChannelId)
            } ?: programs.first()
        }
        .toSortedMap(compareByDescending { it })
        .values
        .toList()
}

/**
 * 同じ自然話数の録画から、実際に視聴する一件を選びます。
 * 完全録画を最優先し、同条件なら視聴開始時のチャンネル、実録画時間、新しい録画の順に選びます。
 */
fun selectPreferredEpisodeRecording(
    programs: List<RecordedProgram>,
    preferredChannelId: String? = null,
): RecordedProgram? = programs.maxWithOrNull(
    compareBy<RecordedProgram>(
        { !it.isPartiallyRecorded },
        { preferredChannelId != null && it.channel?.id == preferredChannelId },
        { it.recordedVideo.duration },
        { it.startTime },
        { it.id },
    ),
)

internal fun parsePrimaryEpisodeNumber(value: String?): Double? =
    value
        ?.substringBefore('・')
        ?.substringBefore('-')
        ?.trim()
        ?.toDoubleOrNull()

internal fun matchesQuickSeriesProgram(
    currentProgram: RecordedProgram,
    candidate: RecordedProgram,
    seriesKey: String,
    seriesTitle: String
): Boolean {
    if (candidate.id == currentProgram.id) return true
    if (currentProgram.seriesId != null && candidate.seriesId != null) {
        return candidate.seriesId == currentProgram.seriesId
    }
    val candidateSeries = candidate.seriesName?.trim().orEmpty()
    val candidateDisplay = candidateSeries.ifBlank {
        TitleNormalizer.extractDisplayTitle(candidate.title)
    }
    return (seriesKey.isNotBlank() && normalizeQuickSeriesKey(candidateDisplay) == seriesKey) ||
        (seriesTitle.isNotBlank() && candidate.title.contains(seriesTitle))
}
