package com.beeregg2001.komorebi.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.isSpecified
import androidx.compose.ui.unit.sp
import com.beeregg2001.komorebi.ui.theme.KomorebiTheme

/**
 * ARIB enclosed broadcast marks matching HonomiTV Web (`ProgramUtils.getEnclosedCharactersRemovalPatterns`).
 * Longer tokens are ordered before shorter prefixes so e.g. `無料` matches before `無` and `字/日英` before `字`.
 */
private val ARIB_ENCLOSED_MARK_REGEX = Regex(
    """\((二|字|再)\)|\[(字/日英|字/日|2ndScr|Lossless|Hi-Res|22\.2|120P|60P|PPV|HDR|SHV|UHD|VOD|無料|5\.1|7\.1|3D|2K|4K|8K|CC|OP|SS|S1|S2|S3|MV|HV|SD|HC|新|終|再|交|映|手|声|多|副|字|文|二|S|B|無|C|双|デ|D|N|W|P|H|天|解|料|前|後|初|生|販|吹|演|移|他|収|・|英|韓|中|d|配)\]"""
)

private data class DecoratedProgramSpec(
    val text: AnnotatedString,
    val symbols: List<String>,
)

private data class TrailingAribSplit(
    val body: String,
    val trailing: String,
    val trailingCount: Int,
)

private fun splitTrailingAribMarks(raw: String): TrailingAribSplit? {
    if (!raw.contains('[') && !raw.contains('(')) return null
    val matches = ARIB_ENCLOSED_MARK_REGEX.findAll(raw).toList()
    if (matches.isEmpty()) return null
    var tailStart = raw.length
    var count = 0
    for (i in matches.lastIndex downTo 0) {
        val m = matches[i]
        val between = raw.substring(m.range.last + 1, tailStart)
        if (between.isBlank()) {
            tailStart = m.range.first
            count++
        } else {
            break
        }
    }
    if (count == 0 || tailStart == 0) return null
    val body = raw.substring(0, tailStart).trimEnd()
    if (body.isEmpty()) return null
    val trailing = raw.substring(tailStart).trimStart()
    return TrailingAribSplit(body = body, trailing = trailing, trailingCount = count)
}

private fun safePrefixWithoutSplittingMark(body: String, maxChars: Int): String {
    if (maxChars >= body.length) return body
    if (maxChars <= 0) return ""
    var end = maxChars
    for (m in ARIB_ENCLOSED_MARK_REGEX.findAll(body)) {
        if (m.range.first < end && end <= m.range.last) {
            end = m.range.first
            break
        }
    }
    return body.substring(0, end).trimEnd()
}

private fun parseDecoratedProgramText(raw: String): DecoratedProgramSpec {
    if (!raw.contains('[') && !raw.contains('(')) {
        return DecoratedProgramSpec(AnnotatedString(raw), emptyList())
    }
    val matches = ARIB_ENCLOSED_MARK_REGEX.findAll(raw).toList()
    if (matches.isEmpty()) {
        return DecoratedProgramSpec(AnnotatedString(raw), emptyList())
    }
    val symbols = LinkedHashSet<String>()
    val annotated = buildAnnotatedString {
        var cursor = 0
        for (match in matches) {
            val range = match.range
            if (range.first > cursor) {
                append(raw.substring(cursor, range.first))
            }
            val symbol = match.groupValues[1].ifEmpty { match.groupValues[2] }
            symbols.add(symbol)
            appendInlineContent(id = symbol, alternateText = "[$symbol]")
            cursor = range.last + 1
        }
        if (cursor < raw.length) {
            append(raw.substring(cursor))
        }
    }
    return DecoratedProgramSpec(annotated, symbols.toList())
}

private fun badgeWidthEm(symbol: String): TextUnit {
    var units = 0f
    for (ch in symbol) {
        units += if (ch.code <= 0x7F) 0.58f else 0.96f
    }
    // Padding + inline margin so single-character marks like 終 / 字 / デ and 2-char marks like 4K form crisp pills.
    return (units + 0.56f).coerceAtLeast(1.44f).em
}

/**
 * Shared TV & Mobile renderer for Japanese broadcast program titles/descriptions.
 * Recognizes ARIB standard enclosed marks (`[終]`, `[字]`, `[デ]`, `[解]`, `[4K]`, `[無料]`, etc.)
 * and renders them as inline theme-accent badges matching HonomiTV Web `.decorate-symbol`.
 */
@Composable
fun DecoratedProgramText(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
    fontSize: TextUnit = TextUnit.Unspecified,
    fontWeight: FontWeight? = null,
    lineHeight: TextUnit = TextUnit.Unspecified,
    overflow: TextOverflow = TextOverflow.Clip,
    softWrap: Boolean = true,
    maxLines: Int = Int.MAX_VALUE,
    minLines: Int = 1,
    preserveTrailingBadges: Boolean = false,
    style: TextStyle = LocalTextStyle.current,
    badgeBackground: Color = KomorebiTheme.colors.accent,
    badgeContentColor: Color = if (badgeBackground.luminance() > 0.72f) Color(0xFF141414) else Color.White,
) {
    val screenWidthDp = LocalConfiguration.current.screenWidthDp
    val trailingSplit = remember(text, preserveTrailingBadges, maxLines) {
        if (preserveTrailingBadges && maxLines != Int.MAX_VALUE) splitTrailingAribMarks(text) else null
    }
    var trimmedBodyLen by remember(text, maxLines, fontSize, style.fontSize, screenWidthDp) { mutableIntStateOf(-1) }
    var lastLayoutWidth by remember(text, maxLines, fontSize, style.fontSize, screenWidthDp) { mutableIntStateOf(0) }
    val effectiveText = remember(text, trailingSplit, trimmedBodyLen) {
        if (trailingSplit != null && trimmedBodyLen >= 0) {
            val prefix = safePrefixWithoutSplittingMark(trailingSplit.body, trimmedBodyLen)
            "${prefix}… ${trailingSplit.trailing}"
        } else {
            text
        }
    }
    val parsed = remember(effectiveText) { parseDecoratedProgramText(effectiveText) }
    if (parsed.symbols.isEmpty()) {
        Text(
            text = effectiveText,
            modifier = modifier,
            color = color,
            fontSize = fontSize,
            fontWeight = fontWeight,
            lineHeight = lineHeight,
            overflow = overflow,
            softWrap = softWrap,
            maxLines = maxLines,
            minLines = minLines,
            style = style,
        )
        return
    }
    val effectiveFontSize = when {
        fontSize.isSpecified -> fontSize
        style.fontSize.isSpecified -> style.fontSize
        else -> 14.sp
    }
    val badgeFontSize = (effectiveFontSize.value * 0.76f).coerceAtLeast(8.5f).sp
    val inlineContent = remember(parsed.symbols, badgeBackground, badgeContentColor, badgeFontSize) {
        parsed.symbols.associateWith { symbol ->
            InlineTextContent(
                placeholder = Placeholder(
                    width = badgeWidthEm(symbol),
                    height = 1.24.em,
                    placeholderVerticalAlign = PlaceholderVerticalAlign.TextCenter,
                ),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 2.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .clip(RoundedCornerShape(4.dp))
                            .background(badgeBackground),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = symbol,
                            color = badgeContentColor,
                            fontSize = badgeFontSize,
                            fontWeight = FontWeight.Bold,
                            lineHeight = badgeFontSize,
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                }
            }
        }
    }
    Text(
        text = parsed.text,
        modifier = modifier,
        color = color,
        fontSize = fontSize,
        fontWeight = fontWeight,
        lineHeight = lineHeight,
        overflow = overflow,
        softWrap = softWrap,
        maxLines = maxLines,
        minLines = minLines,
        inlineContent = inlineContent,
        onTextLayout = { layout ->
            if (trailingSplit != null && layout.lineCount > 0) {
                val width = layout.size.width
                if (lastLayoutWidth > 0 && width > lastLayoutWidth + 4 && trimmedBodyLen >= 0) {
                    lastLayoutWidth = width
                    trimmedBodyLen = -1
                } else {
                    lastLayoutWidth = width
                    if (layout.hasVisualOverflow) {
                        val lastVisibleOffset = layout.getLineEnd(
                            (maxLines - 1).coerceAtMost(layout.lineCount - 1),
                            visibleEnd = true,
                        )
                        val nextLen = if (trimmedBodyLen < 0) {
                            (lastVisibleOffset - trailingSplit.trailingCount * 2 - 2)
                                .coerceIn(1, (trailingSplit.body.length - 1).coerceAtLeast(1))
                        } else {
                            (trimmedBodyLen - 2).coerceAtLeast(1)
                        }
                        if (nextLen != trimmedBodyLen && (trimmedBodyLen < 0 || nextLen < trimmedBodyLen)) {
                            trimmedBodyLen = nextLen
                        }
                    }
                }
            }
        },
        style = style,
    )
}
