package com.beeregg2001.komorebi.common
import android.content.Context
import com.beeregg2001.komorebi.R

import androidx.compose.runtime.staticCompositionLocalOf
import com.beeregg2001.komorebi.data.jikkyo.isKouhakuSimulcast
import com.beeregg2001.komorebi.data.model.Channel
import com.beeregg2001.komorebi.data.model.LiveRowState
import com.beeregg2001.komorebi.data.model.RecordedProgram
import java.time.OffsetDateTime
import java.time.ZonedDateTime
import kotlin.random.Random

val LocalLateNightWatchEnabled = staticCompositionLocalOf { false }
val LocalSpoilerBlurEnabled = staticCompositionLocalOf { false }
val LocalRandomGachaEnabled = staticCompositionLocalOf { true }

// 紅白の同時放送中は各地域の NHK 総合と BSP4K・BS8K が同じ実況を共有する。
// EPG の放送マークや番組の分割位置が異なるため、番組名の完全一致やイベント ID では比較しない。
private val Channel.festivalKey: String
    get() {
        val isGeneral = (type.equals("GR", true) || type.equals("GR-Alt", true)) && name.contains("総合")
        if (isKouhakuSimulcast || (isGeneral && programPresent?.title?.contains("紅白歌合戦") == true)) {
            return "jk1:kouhaku"
        }
        return id
    }

data class JikkyoFestivalAlert(
    val channel: Channel,
    val force: Int,
) {
    val cooldownKey: String get() = channel.festivalKey

    fun bannerText(context: Context): String =
        context.getString(R.string.omake_festival, channel.name, force)
}

/**
 * 深夜2時〜4時台の視聴時に、時計横へ控えめな夜更かしツッコミを返す。
 */
fun lateNightWatchMessage(now: ZonedDateTime): Int? = when (now.hour) {
    2 -> R.string.omake_late_2
    3 -> R.string.omake_late_3
    4 -> R.string.omake_late_4
    else -> null
}

private val QUOTED_SUBTITLE_REGEX = Regex("「[^」]{2,}」")
private val EPISODE_TRAILER_REGEX = Regex("""((?:第\s*[0-9０-９一二三四五六七八九十百]+\s*話|#[0-9０-９]+|EP\.?\s*[0-9０-９]+))\s+(.+)$""", RegexOption.IGNORE_CASE)
private const val BROADCAST_MARK_TOKENS =
    """新|終|再|交|映|手|声|多|副|字|文|CC|OP|二|S|B|SS|無|無料|C|S1|S2|S3|MV|双|デ|D|N|W|P|H|HV|SD|天|解|料|前|後|初|生|販|吹|PPV|演|移|他|収|・|英|韓|中|字/日|字/日英|3D|2ndScr|2K|4K|8K|5\.1|7\.1|22\.2|60P|120P|d|HC|HDR|Hi-Res|Lossless|SHV|UHD|VOD|配|完|HD|R-?15\+?|R-?18\+?|PG-?12"""
private val BROADCAST_MARK_REGEX = Regex(
    """\[(?:$BROADCAST_MARK_TOKENS)\]|[（(](?:$BROADCAST_MARK_TOKENS)[)）]|【(?:新|終|再|字|二|無|無料|吹|解|生|初|完)】|[<＜](?:新|終|再|字|二|無|無料|吹|解|生|初|AT-X|\+Ultra)[>＞]|[\x{1F130}-\x{1F1FF}\x{1F200}-\x{1F251}]""",
    RegexOption.IGNORE_CASE,
)
private val TRAILING_BROADCAST_MARKS_REGEX = Regex("""^(.*?)((?:\s*(?:${BROADCAST_MARK_REGEX.pattern}))+)\s*$""", RegexOption.IGNORE_CASE)

/**
 * 未視聴の録画タイトルからネタバレになりやすいサブタイトル部分を伏せ字にする。
 */
fun maskSpoilerTitle(context: Context, title: String, enabled: Boolean, isWatched: Boolean): String {
    if (!enabled || isWatched || title.isBlank()) return title
    var masked = title
    var changed = false

    if (QUOTED_SUBTITLE_REGEX.containsMatchIn(masked)) {
        masked = QUOTED_SUBTITLE_REGEX.replace(masked, "「██████」")
        changed = true
    }

    if (!changed) {
        val epMatch = EPISODE_TRAILER_REGEX.find(masked)
        if (epMatch != null) {
            val trailer = epMatch.groupValues[2]
            if (BROADCAST_MARK_REGEX.replace(trailer, "").isNotBlank()) {
                val trailingMarks = TRAILING_BROADCAST_MARKS_REGEX.find(trailer)
                    ?.groupValues?.get(2)?.trim()?.takeIf { it.isNotEmpty() }
                val suffix = if (trailingMarks != null) " $trailingMarks" else ""
                masked = masked.substring(0, epMatch.range.first) +
                    context.getString(R.string.omake_spoiler_title, epMatch.groupValues[1], suffix)
            }
        }
    }
    return masked
}

/**
 * 未視聴エピソードの単独サブタイトル（話数セル等）を伏せ字にする。
 */
fun maskSpoilerSubtitle(
    context: Context,
    subtitle: String?,
    episodeNumber: String?,
    enabled: Boolean,
    isWatched: Boolean,
): String? {
    val raw = subtitle?.takeIf { it.isNotBlank() } ?: return null
    if (!enabled || isWatched) return raw
    if (BROADCAST_MARK_REGEX.replace(raw, "").isBlank()) return raw
    val maskedTitle = maskSpoilerTitle(context, raw, enabled = true, isWatched = false)
    if (maskedTitle != raw) return maskedTitle
    return episodeNumber?.takeIf { it.isNotBlank() }?.let { context.getString(R.string.omake_spoiler_episode, it) }
        ?: context.getString(R.string.omake_spoiler_hidden)
}

/**
 * CM緊急退避用：現在のチャンネル以外で最も実況勢いが高い視聴可能チャンネルを選ぶ。
 */
fun pickCmEscapeChannel(
    channels: List<Channel>,
    currentChannelId: String,
): Channel? = channels
    .asSequence()
    .filter { it.id != currentChannelId && !it.is_subchannel && it.isWatchable }
    .filter { (it.jikkyoForce ?: 0) > 0 }
    .maxByOrNull { it.jikkyoForce ?: 0 }

/**
 * 実況勢いがしきい値を超えたチャンネルを検出する（同一チャンネルはクールダウン中は再通知しない）。
 */
fun detectJikkyoFestival(
    rows: List<LiveRowState>,
    currentChannelId: String?,
    alertedAtMillis: Map<String, Long>,
    nowMillis: Long,
    threshold: Int = 500,
    cooldownMillis: Long = 10 * 60_000L,
): JikkyoFestivalAlert? {
    val channels = rows.asSequence().flatMap { it.channels.asSequence() }
    val currentKey = currentChannelId?.let { id ->
        channels.firstOrNull { it.channel.id == id }?.channel?.festivalKey
    }
    val hottest = channels
        .filter { !it.channel.is_subchannel && it.channel.festivalKey != currentKey }
        .filter { (it.jikkyoForce ?: 0) >= threshold }
        .filter { state ->
            val last = alertedAtMillis[state.channel.festivalKey]
            last == null || (nowMillis - last) >= cooldownMillis
        }
        .maxByOrNull { it.jikkyoForce ?: 0 }
        ?: return null
    return JikkyoFestivalAlert(
        channel = hottest.channel,
        force = hottest.jikkyoForce ?: return null,
    )
}

data class UnwatchedBacklogSummary(
    val count: Int,
    val totalSeconds: Long,
) {
    fun label(context: Context): String {
            val totalMinutes = (totalSeconds / 60L).coerceAtLeast(0L)
            val hours = totalMinutes / 60L
            val mins = totalMinutes % 60L
            val durationText = when {
                hours > 0 && mins > 0 -> context.getString(R.string.omake_hours_minutes, hours, mins)
                hours > 0 -> context.getString(R.string.omake_hours, hours)
                else -> context.getString(R.string.omake_minutes, mins)
            }
            return context.getString(R.string.omake_backlog, count, durationText)
        }
}

/**
 * 未視聴録画の本数と合計再生時間を集計する（積み録画プレッシャー表示用）。
 */
fun summarizeUnwatchedBacklog(
    programs: List<RecordedProgram>,
    watchedProgramIds: Set<Int> = emptySet(),
): UnwatchedBacklogSummary? {
    var count = 0
    var totalSeconds = 0L
    for (p in programs) {
        if (p.playbackPosition > 5.0 || p.id in watchedProgramIds) continue
        count++
        val dur = if (p.duration > 0.0) p.duration else p.recordedVideo.duration
        if (dur > 0.0) totalSeconds += dur.toLong()
    }
    if (count == 0) return null
    return UnwatchedBacklogSummary(count = count, totalSeconds = totalSeconds)
}

/**
 * 今期・前期（直近2クール）の放送開始境界（JST等の現在オフセット基準）を返す。
 */
fun recentTwoSeasonsCutoff(now: OffsetDateTime = OffsetDateTime.now()): OffsetDateTime {
    val currentQuarterStartMonth = ((now.monthValue - 1) / 3) * 3 + 1
    val currentQuarterStart = now
        .withMonth(currentQuarterStartMonth)
        .withDayOfMonth(1)
        .withHour(0)
        .withMinute(0)
        .withSecond(0)
        .withNano(0)
    return currentQuarterStart.minusMonths(3)
}

/**
 * 今期・前期のシリーズからランダムに1作品を選び、次に観るべきエピソード（未視聴の最古話、なければ最新話）を返す。
 */
fun pickRandomRecentSeasonSeriesProgram(
    groupedSeries: Map<String, List<RecordedProgram>>,
    now: OffsetDateTime = OffsetDateTime.now(),
    random: Random = Random.Default,
): Pair<String, RecordedProgram>? {
    val cutoff = recentTwoSeasonsCutoff(now)
    val eligible = groupedSeries.entries.mapNotNull { (seriesTitle, episodes) ->
        val playable = episodes.filter { ep ->
            ep.isRecording || ep.recordedVideo.status == "Recording" || (ep.recordedVideo.hasKeyFrames ?: true)
        }
        if (playable.isEmpty()) return@mapNotNull null
        val hasRecentEpisode = playable.any { ep ->
            val start = runCatching { OffsetDateTime.parse(ep.startTime) }.getOrNull()
            start != null && !start.isBefore(cutoff)
        }
        if (!hasRecentEpisode) return@mapNotNull null
        seriesTitle to playable
    }
    if (eligible.isEmpty()) return null
    val (seriesTitle, episodes) = eligible[random.nextInt(eligible.size)]
    val picked = episodes
        .filter { it.playbackPosition <= 5.0 }
        .minByOrNull { it.startTime }
        ?: episodes.maxByOrNull { it.startTime }
        ?: return null
    return seriesTitle to picked
}

private val KUSA_WORD_REGEX = Regex("(草|[wｗ]{2,}|ﾜﾛﾀ|ワロタ)", RegexOption.IGNORE_CASE)
private val KITA_WORD_REGEX = Regex("(ｷﾀ|キタ|きたー|来たー)")

/**
 * 実況コメント中の定番ワード（「草」「ｷﾀ━」）をカウントする。
 */
class JikkyoWordCounter {
    var kusaCount: Int = 0
        private set
    var kitaCount: Int = 0
        private set

    fun record(text: String) {
        if (text.isBlank()) return
        if (KUSA_WORD_REGEX.containsMatchIn(text)) kusaCount++
        if (KITA_WORD_REGEX.containsMatchIn(text)) kitaCount++
    }

    fun reset() {
        kusaCount = 0
        kitaCount = 0
    }

    fun formatSummary(context: Context): String? {
        val parts = buildList {
            if (kusaCount > 0) add(context.getString(R.string.omake_kusa, kusaCount))
            if (kitaCount > 0) add(context.getString(R.string.omake_kita, kitaCount))
        }
        return if (parts.isEmpty()) null else context.getString(R.string.omake_summary, parts.joinToString(" · "))
    }
}
