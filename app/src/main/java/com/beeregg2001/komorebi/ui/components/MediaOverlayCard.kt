@file:OptIn(androidx.tv.material3.ExperimentalTvMaterial3Api::class)

package com.beeregg2001.komorebi.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.beeregg2001.komorebi.ui.theme.KomorebiTheme

private val OverlayCardRadius = 8.dp
private const val OverlayCardFocusedScale = 1.02f

/**
 * 放送中・Jellyfin 共通の 16:10 オーバーレイカード。
 * サムネイル前面にグラデーションスクリムとタイトル・メタ情報・右上バッジ・右下スロットを重ねる。
 */
@Composable
fun MediaOverlayCard(
    title: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String = "",
    subtitleColor: Color = Color.White,
    aspectRatio: Float = 16f / 10f,
    accentBarVisible: Boolean = false,
    topEndBadge: String? = null,
    topEndBadgeHighlighted: Boolean = false,
    topEndBadgeFontSize: TextUnit = 12.sp,
    bottomProgress: Float? = null,
    showGradient: Boolean = true,
    onLongClick: (() -> Unit)? = null,
    bottomEndContent: (@Composable RowScope.() -> Unit)? = null,
    imageContent: @Composable BoxScope.() -> Unit,
) {
    val colors = KomorebiTheme.colors
    val shape = RoundedCornerShape(OverlayCardRadius)
    val badgeTextColor = if (topEndBadgeHighlighted) {
        if (colors.accent.luminance() > 0.5f) Color.Black else Color.White
    } else {
        Color.White
    }

    Surface(
        onClick = onClick,
        modifier = modifier
            .aspectRatio(aspectRatio)
            .then(
                if (onLongClick != null) {
                    Modifier.tvConfirmOrMenuAction(onClick = onClick, onMenuAction = onLongClick)
                } else {
                    Modifier
                }
            ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = OverlayCardFocusedScale),
        shape = ClickableSurfaceDefaults.shape(shape),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = colors.surface,
            contentColor = colors.textPrimary,
            focusedContainerColor = colors.surface,
            focusedContentColor = colors.textPrimary,
        ),
        border = ClickableSurfaceDefaults.border(
            border = Border(BorderStroke(1.dp, colors.textPrimary.copy(alpha = 0.10f)), shape = shape),
            focusedBorder = Border(BorderStroke(2.5.dp, colors.accent), shape = shape),
        ),
    ) {
        Box(Modifier.fillMaxSize().clip(shape)) {
            imageContent()

            if (showGradient) {
                Box(
                    Modifier
                        .matchParentSize()
                        .background(
                            Brush.verticalGradient(
                                0f to Color.Transparent,
                                0.38f to Color.Black.copy(alpha = 0.12f),
                                1f to Color.Black.copy(alpha = 0.90f),
                            )
                        )
                )
            }

            if (accentBarVisible) {
                Box(
                    Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                        .height(4.dp)
                        .background(colors.accent)
                )
            }

            if (!topEndBadge.isNullOrBlank()) {
                Text(
                    text = topEndBadge,
                    color = badgeTextColor,
                    fontSize = topEndBadgeFontSize,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = TextStyle(
                        shadow = Shadow(Color.Black.copy(alpha = 0.55f), Offset(0f, 1f), 4f),
                    ),
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(top = 8.dp, end = 9.dp)
                        .background(
                            if (topEndBadgeHighlighted) colors.accent else Color.Black.copy(alpha = 0.58f),
                            RoundedCornerShape(4.dp),
                        )
                        .padding(horizontal = 6.dp, vertical = 3.dp),
                )
            }

            Column(
                Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .padding(
                        start = 9.dp,
                        end = 9.dp,
                        top = 8.dp,
                        bottom = if (bottomProgress != null && bottomProgress > 0f) 10.dp else 8.dp,
                    )
            ) {
                Text(
                    text = title,
                    color = Color.White,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    lineHeight = 17.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    style = TextStyle(
                        shadow = Shadow(Color.Black.copy(alpha = 0.85f), Offset(0f, 1f), 5f),
                    ),
                )
                if (subtitle.isNotBlank() || bottomEndContent != null) {
                    Spacer(Modifier.height(4.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = subtitle,
                            color = subtitleColor,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            style = TextStyle(
                                shadow = Shadow(Color.Black.copy(alpha = 0.9f), Offset(0f, 1f), 4f),
                            ),
                            modifier = Modifier.weight(1f),
                        )
                        if (bottomEndContent != null) {
                            Spacer(Modifier.width(6.dp))
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(3.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                content = bottomEndContent,
                            )
                        }
                    }
                }
            }

            if (bottomProgress != null && bottomProgress > 0f) {
                Box(
                    Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .height(3.dp)
                        .background(Color.White.copy(alpha = 0.22f))
                ) {
                    Box(
                        Modifier
                            .fillMaxWidth(bottomProgress.coerceIn(0f, 1f))
                            .fillMaxHeight()
                            .background(colors.accent)
                    )
                }
            }
        }
    }
}
