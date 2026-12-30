package moe.huggy.honorebi.ui.mobile

import com.beeregg2001.komorebi.data.model.Channel
import java.text.Normalizer
import java.time.OffsetDateTime
import kotlin.math.max
import kotlin.math.min

/**
 * 1:1 port of HonomiTV Web `TV/Home.vue` `HomeChannel` merging logic:
 * merges terrestrial (`GR` / `GR-Alt`) channels currently airing the same program
 * into a single card with clickable alternate-channel logo links.
 */
internal data class MergedLiveChannel(
    val key: String,
    val representative: Channel,
    val channels: List<Channel>,
    val jikkyoForce: Int?,
    val viewerCount: Int?,
) {
    val alternateChannels: List<Channel>
        get() = channels.filter { it.id != representative.id }
}

private val FALLBACK_PREFERRED_REGIONS = setOf(
    "大阪府", "滋賀県", "京都府", "兵庫県", "奈良県", "和歌山県",
)

private val ENCLOSED_PAREN_PATTERN = Regex("""\((?:二|字|再)\)""")
private val ENCLOSED_BRACKET_PATTERN = Regex(
    """\[(?:新|終|再|交|映|手|声|多|副|字|文|CC|OP|二|S|B|SS|無|無料|""" +
        """C|S1|S2|S3|MV|双|デ|D|N|W|P|H|HV|SD|天|解|料|前|後|初|生|販|吹|PPV|""" +
        """演|移|他|収|・|英|韓|中|字/日|字/日英|3D|2ndScr|2K|4K|8K|5\.1|7\.1|22\.2|60P|120P|d|HC|HDR|Hi-Res|Lossless|SHV|UHD|VOD|配)]"""
)
private val WHITESPACE_PATTERN = Regex("""\s+""")

internal fun buildMergedLiveChannels(
    channels: List<Channel>,
    preferredRegion: String? = null,
): List<MergedLiveChannel> {
    val result = mutableListOf<MutableMergedLiveChannel>()
    val mergedByBaseKey = mutableMapOf<String, MutableList<MutableMergedLiveChannel>>()

    for (channel in channels) {
        val baseKey = mergeBaseKeyFor(channel)
        if (baseKey == null) {
            result += MutableMergedLiveChannel(
                key = "channel:${channel.id}",
                representative = channel,
                channels = mutableListOf(channel),
                jikkyoForce = channel.jikkyoForce,
                viewerCount = channel.viewerCount,
            )
            continue
        }

        val candidates = mergedByBaseKey.getOrPut(baseKey) { mutableListOf() }
        val existing = candidates.firstOrNull { entry -> canMerge(entry, channel) }
        if (existing != null) {
            existing.channels += channel
            existing.representative = selectRepresentative(existing.channels, preferredRegion)
            existing.viewerCount = if (existing.viewerCount != null && channel.viewerCount != null) {
                existing.viewerCount!! + channel.viewerCount
            } else {
                null
            }
            if (channel.jikkyoForce != null) {
                existing.jikkyoForce = max(existing.jikkyoForce ?: 0, channel.jikkyoForce)
            }
            continue
        }

        val created = MutableMergedLiveChannel(
            key = "$baseKey\u0000${channel.id}",
            representative = channel,
            channels = mutableListOf(channel),
            jikkyoForce = channel.jikkyoForce,
            viewerCount = channel.viewerCount,
        )
        candidates += created
        result += created
    }

    return result.map {
        MergedLiveChannel(
            key = it.key,
            representative = it.representative,
            channels = it.channels.toList(),
            jikkyoForce = it.jikkyoForce,
            viewerCount = it.viewerCount,
        )
    }
}

private class MutableMergedLiveChannel(
    val key: String,
    var representative: Channel,
    val channels: MutableList<Channel>,
    var jikkyoForce: Int?,
    var viewerCount: Int?,
)

private fun mergeBaseKeyFor(channel: Channel): String? {
    val isTerrestrial = channel.type.equals("GR", ignoreCase = true) ||
        channel.type.equals("GR-Alt", ignoreCase = true)
    if (!isTerrestrial) return null
    if (channel.programPresent == null) return null
    return "GR"
}

private fun selectRepresentative(channels: List<Channel>, preferredRegion: String?): Channel {
    if (!preferredRegion.isNullOrBlank()) {
        channels.firstOrNull { ch ->
            ch.terrestrialRegions?.any { it == preferredRegion } == true
        }?.let { return it }
    }
    channels.firstOrNull { ch ->
        ch.terrestrialRegions?.any { it in FALLBACK_PREFERRED_REGIONS } == true
    }?.let { return it }
    return channels.first()
}

private fun canMerge(existing: MutableMergedLiveChannel, candidate: Channel): Boolean =
    existing.channels.any { member ->
        isSameProgramTime(member, candidate) && isSameProgramTitle(member, candidate)
    }

private fun isSameProgramTime(first: Channel, second: Channel): Boolean {
    val p1 = first.programPresent ?: return false
    val p2 = second.programPresent ?: return false
    val s1 = parseIsoMillis(p1.startTime) ?: return false
    val e1 = parseIsoMillis(p1.endTime) ?: return false
    val s2 = parseIsoMillis(p2.startTime) ?: return false
    val e2 = parseIsoMillis(p2.endTime) ?: return false
    val overlap = max(0L, min(e1, e2) - max(s1, s2))
    val longer = max(e1 - s1, e2 - s2)
    return longer > 0L && overlap.toDouble() / longer.toDouble() >= 0.8
}

private fun parseIsoMillis(iso: String): Long? =
    runCatching { OffsetDateTime.parse(iso).toInstant().toEpochMilli() }.getOrNull()

private fun isSameProgramTitle(first: Channel, second: Channel): Boolean {
    val p1 = first.programPresent ?: return false
    val p2 = second.programPresent ?: return false
    val t1 = normalizeProgramTitleForMerge(p1.title)
    val t2 = normalizeProgramTitleForMerge(p2.title)
    if (t1.isEmpty() || t2.isEmpty()) return false
    if (t1 == t2) return true
    val shorter = min(t1.length, t2.length)
    if (shorter >= 4 && (t1.startsWith(t2) || t2.startsWith(t1))) return true
    return titleSimilarity(t1, t2) >= 0.8
}

internal fun normalizeProgramTitleForMerge(title: String): String {
    var normalized = Normalizer.normalize(title, Normalizer.Form.NFKC)
    normalized = ENCLOSED_PAREN_PATTERN.replace(normalized, "")
    normalized = ENCLOSED_BRACKET_PATTERN.replace(normalized, "")
    return WHITESPACE_PATTERN.replace(normalized, "").trim()
}

internal fun titleSimilarity(first: String, second: String): Double {
    val a = first.codePoints().toArray()
    val b = second.codePoints().toArray()
    val longer = max(a.size, b.size)
    if (longer == 0) return 1.0
    var prev = IntArray(b.size + 1) { it }
    for (i in a.indices) {
        val curr = IntArray(b.size + 1)
        curr[0] = i + 1
        for (j in b.indices) {
            val cost = if (a[i] == b[j]) 0 else 1
            curr[j + 1] = min(
                min(curr[j] + 1, prev[j + 1] + 1),
                prev[j] + cost,
            )
        }
        prev = curr
    }
    return 1.0 - prev[b.size].toDouble() / longer.toDouble()
}
