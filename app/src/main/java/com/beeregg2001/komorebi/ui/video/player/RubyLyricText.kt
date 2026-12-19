@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class, androidx.tv.material3.ExperimentalTvMaterial3Api::class)

package com.beeregg2001.komorebi.ui.video.player

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.LastBaseline
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.TextUnit
import androidx.tv.material3.Text
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinRubySpan

/** Displays each reading above its associated surface while preserving line wrapping. */
@Composable
internal fun RubyLyricText(
    text: String,
    spans: List<JellyfinRubySpan>,
    fontSize: TextUnit,
    lineHeight: TextUnit,
    color: Color,
    modifier: Modifier = Modifier,
    fontWeight: FontWeight = FontWeight.Normal,
    style: TextStyle = TextStyle.Default,
) {
    if (spans.none { !it.ruby.isNullOrBlank() }) {
        Text(text = text, modifier = modifier, style = style, fontSize = fontSize,
            lineHeight = lineHeight, color = color, fontWeight = fontWeight)
        return
    }
    FlowRow(modifier = modifier) {
        spans.forEach { span ->
            Column(
                modifier = Modifier.alignBy(LastBaseline),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(text = span.ruby ?: " ", fontSize = fontSize * 0.38f,
                    lineHeight = fontSize * 0.48f, color = color, textAlign = TextAlign.Center)
                Text(text = span.text, style = style, fontSize = fontSize,
                    lineHeight = lineHeight, color = color, fontWeight = fontWeight,
                    textAlign = TextAlign.Center)
            }
        }
    }
}
