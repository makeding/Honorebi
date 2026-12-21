package com.beeregg2001.komorebi.ui.components
import androidx.compose.ui.res.stringResource
import com.beeregg2001.komorebi.R

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text

private val PaidBadgeBg = Color(0x2EF59E0B)
private val PaidBadgeBorder = Color(0x7AFBBF24)
private val PaidBadgeText = Color(0xFFFCD34D)

/**
 * Compact badge indicating a channel airs paid/subscription programs (`has_paid_program`).
 */
@Composable
fun PaidProgramBadge(
    modifier: Modifier = Modifier,
    compact: Boolean = false,
) {
    Box(
        modifier = modifier
            .background(PaidBadgeBg, RoundedCornerShape(4.dp))
            .border(0.75.dp, PaidBadgeBorder, RoundedCornerShape(4.dp))
            .padding(horizontal = if (compact) 4.dp else 6.dp, vertical = if (compact) 1.dp else 2.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = stringResource(if (compact) R.string.components_paid_channel else R.string.components_paid_program),
            style = MaterialTheme.typography.labelSmall.copy(
                fontSize = if (compact) 9.sp else 10.sp,
                fontWeight = FontWeight.Bold,
                lineHeight = if (compact) 11.sp else 12.sp,
                platformStyle = PlatformTextStyle(includeFontPadding = false),
                lineHeightStyle = LineHeightStyle(
                    alignment = LineHeightStyle.Alignment.Center,
                    trim = LineHeightStyle.Trim.Both,
                ),
            ),
            color = PaidBadgeText,
            maxLines = 1,
        )
    }
}
