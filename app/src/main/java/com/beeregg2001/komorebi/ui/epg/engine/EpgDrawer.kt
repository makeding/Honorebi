package com.beeregg2001.komorebi.ui.epg.engine

import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.text.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.beeregg2001.komorebi.data.model.ReserveItem
import com.beeregg2001.komorebi.data.util.EpgUtils
import java.time.OffsetDateTime
import java.time.format.TextStyle as JavaTextStyle
import java.util.*

data class EpgAnimValues(
    val scrollX: Float,
    val scrollY: Float,
    val animX: Float,
    val animY: Float,
    val animH: Float
)

class EpgDrawer(
    private val config: EpgConfig,
    private val textMeasurer: TextMeasurer,
    private val paidLabel: String
) {
    // ★ 最適化: 毎フレーム生成されていたオブジェクトをインスタンス field へ退避する。
    //   dashPathEffect は予約枠のある番組ごと・毎フレーム生成されていた。
    private val reserveDashEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 5f), 0f)

    // ★ 最適化: ジャンルごとの水平グラデーション Brush を [1f, cwPx - 1f] のローカル座標でキャッシュし、
    //   各セルは translate(left = x) 内で描画することで毎セル・毎フレームの Shader 生成をゼロにする。
    private enum class CellBgVariant { NORMAL, PAST, PARTIAL, DUPLICATED }

    private data class GenreBrushKey(
        val majorGenre: String?,
        val isPast: Boolean,
        val isDarkTheme: Boolean,
        val variant: CellBgVariant,
        val isFocusedOverlay: Boolean,
    )

    private val genreBrushCache = HashMap<GenreBrushKey, Brush>(64)

    internal val cachedGenreBrushCount: Int
        get() = genreBrushCache.size

    private fun getOrCreateGenreBrush(
        majorGenre: String?,
        genreColor: Color,
        bgColor: Color,
        isPast: Boolean,
        isDarkTheme: Boolean,
        variant: CellBgVariant,
        isFocusedOverlay: Boolean,
    ): Brush {
        val key = GenreBrushKey(majorGenre, isPast, isDarkTheme, variant, isFocusedOverlay)
        return genreBrushCache.getOrPut(key) {
            val startAlpha =
                if (isPast) (if (isDarkTheme) 0.1f else 0.03f) else (if (isDarkTheme) 0.2f else 0.06f)
            val endAlpha =
                if (isPast) 0.0f else (if (isDarkTheme) 0.05f else 0.01f)
            val baseColor = if (isFocusedOverlay) bgColor else bgColor.compositeOver(config.colorBg)
            val startColor = genreColor.copy(alpha = startAlpha).compositeOver(baseColor)
            val endColor = genreColor.copy(alpha = endAlpha).compositeOver(baseColor)
            Brush.horizontalGradient(
                colors = listOf(startColor, endColor),
                startX = 1f,
                endX = (config.cwPx - 1f).coerceAtLeast(2f),
            )
        }
    }

    // ★ 最適化: フォーカス中番組の終了時刻の 1 件メモ。
    //   従来はフォーカス枠の描画で毎フレーム OffsetDateTime.parse() を呼んでおり、
    //   フォーカス移動アニメーション中に最も重い処理になっていた。
    //   描画はメインスレッド単独なので単純な 1 件キャッシュで十分。
    private var focusEndTimeKey: String? = null
    private var focusEndTimeMs: Long = 0L

    // ★ 最適化: baseTime / limitTime のエポックミリ秒メモ。
    //   現在時刻線の判定で毎フレーム OffsetDateTime.now() と Duration.between を
    //   呼んでいたのを、ミリ秒同士の比較・減算に置き換えるため。
    private var cachedBaseTime: OffsetDateTime? = null
    private var cachedBaseTimeMs: Long = 0L
    private var cachedLimitTime: OffsetDateTime? = null
    private var cachedLimitTimeMs: Long = 0L

    private fun baseTimeMs(baseTime: OffsetDateTime): Long {
        if (cachedBaseTime != baseTime) {
            cachedBaseTime = baseTime
            cachedBaseTimeMs = baseTime.toInstant().toEpochMilli()
        }
        return cachedBaseTimeMs
    }

    private fun limitTimeMs(limitTime: OffsetDateTime): Long {
        if (cachedLimitTime != limitTime) {
            cachedLimitTime = limitTime
            cachedLimitTimeMs = limitTime.toInstant().toEpochMilli()
        }
        return cachedLimitTimeMs
    }

    private fun focusProgramEndMs(endTime: String?): Long {
        val key = endTime ?: return 0L
        if (focusEndTimeKey != key) {
            focusEndTimeKey = key
            focusEndTimeMs = try {
                OffsetDateTime.parse(key).toInstant().toEpochMilli()
            } catch (e: Exception) {
                0L
            }
        }
        return focusEndTimeMs
    }

    @RequiresApi(Build.VERSION_CODES.O)
    fun draw(
        drawScope: DrawScope,
        state: EpgState,
        animValues: EpgAnimValues,
        logoPainters: List<Painter>,
        guidePainters: Map<String, Painter>,
        isGridFocused: Boolean,
        reserveMap: Map<String, ReserveItem>,
        clockPainter: Painter,
        timeFormat: String // ★ 追加: SettingsViewModelから渡される時間フォーマット("12H" or "24H")
    ) {
        with(drawScope) {
            val curX = animValues.scrollX
            val curY = animValues.scrollY
            // ★ 最適化: 毎フレームの OffsetDateTime.now() を廃止し、ミリ秒だけで判定する
            val nowMs = System.currentTimeMillis()

            val isDarkTheme = config.colorBg.luminance() < 0.5f

            // ==========================================
            // 1. 番組表メインエリア (Program Grid)
            // ==========================================
            clipRect(left = config.twPx, top = config.hhAreaPx) {
                val startCol = ((-curX) / config.cwPx).toInt().coerceAtLeast(0)
                val endCol = ((-curX + size.width - config.twPx) / config.cwPx).toInt()
                    .coerceAtMost(state.uiChannels.lastIndex)

                if (startCol <= endCol && state.uiChannels.isNotEmpty()) {
                    val visibleTopY = -curY
                    val visibleBottomY = size.height - config.hhAreaPx - curY

                    for (c in startCol..endCol) {
                        val uiChannel = state.uiChannels[c]
                        val x = config.twPx + curX + (c * config.cwPx)

                        for (uiProg in uiChannel.uiPrograms) {
                            if (uiProg.topY + uiProg.height < visibleTopY) continue
                            if (uiProg.topY > visibleBottomY) break

                            val py = config.hhAreaPx + curY + uiProg.topY
                            val ph = uiProg.height
                            val isPast = uiProg.endTimeMs < nowMs
                            val isEmpty = uiProg.isEmpty
                            val p = uiProg.program

                            val reserve = reserveMap[p.id]
                            val isPartial =
                                reserve != null && (reserve.recordingAvailability == "Partial" || reserve.recordingAvailability == "Partially")
                            val isDuplicated =
                                reserve != null && (reserve.recordingAvailability == "None" || reserve.recordingAvailability.equals(
                                    "unavailable",
                                    ignoreCase = true
                                ))

                            clipRect(
                                left = x,
                                top = config.hhAreaPx,
                                right = x + config.cwPx,
                                bottom = size.height
                            ) {
                                val bgColor = when {
                                    isPartial -> config.colorReserveBorderPartial.copy(alpha = 0.2f)
                                    isDuplicated -> config.colorReserveBgDuplicated
                                    isEmpty -> config.colorProgramEmpty
                                    isPast -> config.colorProgramPast
                                    else -> config.colorProgramNormal
                                }

                                if (!isEmpty) {
                                    val majorGenre = p.genres?.firstOrNull()?.major
                                    val genreColor = EpgUtils.getGenreColor(majorGenre)
                                    val variant = when {
                                        isPartial -> CellBgVariant.PARTIAL
                                        isDuplicated -> CellBgVariant.DUPLICATED
                                        isPast -> CellBgVariant.PAST
                                        else -> CellBgVariant.NORMAL
                                    }
                                    val gradientBrush = getOrCreateGenreBrush(
                                        majorGenre = majorGenre,
                                        genreColor = genreColor,
                                        bgColor = bgColor,
                                        isPast = isPast,
                                        isDarkTheme = isDarkTheme,
                                        variant = variant,
                                        isFocusedOverlay = false,
                                    )

                                    translate(left = x) {
                                        drawRect(
                                            brush = gradientBrush,
                                            topLeft = Offset(1f, py + 1f),
                                            size = Size((config.cwPx - 2f).coerceAtLeast(0f), (ph - 2f).coerceAtLeast(0f))
                                        )

                                        drawRect(
                                            color = genreColor,
                                            topLeft = Offset(1f, py + 1f),
                                            size = Size(6f, (ph - 2f).coerceAtLeast(0f))
                                        )
                                    }
                                } else {
                                    drawRect(
                                        color = bgColor,
                                        topLeft = Offset(x + 1f, py + 1f),
                                        size = Size(config.cwPx - 2f, (ph - 2f).coerceAtLeast(0f))
                                    )
                                }

                                if (ph > 20f) {
                                    val iconSize = 12.sp.toPx()
                                    val iconPadding = 2.dp.toPx()
                                    val iconOffset =
                                        if (reserve != null) iconSize + iconPadding else 0f

                                    val titleColor =
                                        if (isPast || isEmpty) config.colorTextPast else config.colorTextPrimary
                                    val titleLayout = state.textLayoutCache.getOrPut(p.id) {
                                        textMeasurer.measure(
                                            text = p.title,
                                            style = config.styleTitle.copy(color = titleColor),
                                            constraints = Constraints(
                                                maxWidth = (config.cwPx - 16f - iconOffset).toInt()
                                                    .coerceAtLeast(0),
                                                maxHeight = (ph - 12f).toInt().coerceAtLeast(0)
                                            ),
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    val titleH = titleLayout.size.height.toFloat()
                                    val imagePainter = p.gguideImageUrl?.let { guidePainters[it] }
                                    val imageSlot = if (imagePainter != null && ph - titleH > 65f) {
                                        minOf(config.cwPx * 0.5f, (ph - titleH - 24f) * 0.5f)
                                    } else 0f

                                    var descLayout: TextLayoutResult? = null
                                    var descH = 0f
                                    if (!isEmpty && (ph - titleH - imageSlot - 16f) > 20f && !p.description.isNullOrBlank()) {
                                        val descColor =
                                            if (isPast) config.colorTextPast else config.colorTextSecondary
                                        val descKey = p.id + "d" + imageSlot.toInt()
                                        descLayout = state.textLayoutCache.getOrPut(descKey) {
                                            textMeasurer.measure(
                                                text = p.description,
                                                style = config.styleDesc.copy(color = descColor),
                                                constraints = Constraints(
                                                    maxWidth = (config.cwPx - 16f).toInt(),
                                                    maxHeight = (ph - titleH - imageSlot - 20f).toInt()
                                                        .coerceAtLeast(0)
                                                ),
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        descH = descLayout.size.height.toFloat()
                                    }

                                    val textTotalH =
                                        titleH + imageSlot + if (descLayout != null) descH + 2f else 0f
                                    val baseShiftY = maxOf(0f, config.hhAreaPx - py)
                                    val maxShiftY = maxOf(0f, ph - 16f - textTotalH)
                                    val shiftY = minOf(baseShiftY, maxShiftY)
                                    val titleY = py + 8f + shiftY

                                    if (reserve != null) {
                                        val iconY = titleY + (titleH - iconSize) / 2
                                        if (reserve.isRecordingInProgress) {
                                            drawCircle(
                                                color = Color(0xFFE53935),
                                                radius = iconSize / 2,
                                                center = Offset(
                                                    x + 10f + iconSize / 2,
                                                    iconY + iconSize / 2
                                                )
                                            )
                                        } else {
                                            val clockColor =
                                                if (isPartial) config.colorReserveBorderPartial else Color.Red
                                            translate(left = x + 10f, top = iconY) {
                                                with(clockPainter) {
                                                    draw(
                                                        size = Size(iconSize, iconSize),
                                                        colorFilter = ColorFilter.tint(clockColor)
                                                    )
                                                }
                                            }
                                        }
                                    }

                                    if (titleY + titleH > config.hhAreaPx) {
                                        drawText(
                                            titleLayout,
                                            topLeft = Offset(x + 10f + iconOffset, titleY)
                                        )
                                    }
                                    if (descLayout != null) {
                                        val descY = titleY + titleH + imageSlot + 2f
                                        if (descY + descH > config.hhAreaPx) {
                                            drawText(descLayout, topLeft = Offset(x + 10f, descY))
                                        }
                                    }
                                    val imageTop = titleY + titleH + 2f
                                    if (imagePainter != null && imageSlot > 0f) {
                                        val width = config.cwPx - 20f
                                        val intrinsic = imagePainter.intrinsicSize
                                        if (intrinsic.isSpecified && intrinsic.width > 0f && intrinsic.height > 0f) {
                                            val scale = minOf(width / intrinsic.width, (imageSlot - 4f) / intrinsic.height)
                                            val imageSize = Size(intrinsic.width * scale, intrinsic.height * scale)
                                            translate(left = x + 10f, top = imageTop) {
                                                with(imagePainter) { draw(imageSize) }
                                            }
                                        }
                                    }
                                }

                                if (reserve != null) {
                                    val borderColor =
                                        if (isPartial) config.colorReserveBorderPartial else config.colorReserveBorder
                                    drawRoundRect(
                                        color = borderColor,
                                        topLeft = Offset(x + 2f, py + 2f),
                                        size = Size(config.cwPx - 4f, (ph - 4f).coerceAtLeast(0f)),
                                        cornerRadius = CornerRadius(4f),
                                        style = Stroke(width = 5f, pathEffect = reserveDashEffect)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // ==========================================
            // 2. 現在時刻線 (Current Time Line)
            // ==========================================
            val baseMs = baseTimeMs(state.baseTime)
            val limitMs = limitTimeMs(state.limitTime)
            if (nowMs > baseMs && nowMs < limitMs) {
                val nowOff = ((nowMs - baseMs) / 60_000L).toFloat()
                val nowY = config.hhAreaPx + curY + (nowOff / 60f * config.hhPx)
                if (nowY > config.hhAreaPx && nowY < size.height) {
                    drawLine(
                        config.colorCurrentTimeLine,
                        Offset(config.twPx, nowY),
                        Offset(size.width, nowY),
                        strokeWidth = 3f
                    )
                    drawCircle(
                        config.colorCurrentTimeLine,
                        radius = 6f,
                        center = Offset(config.twPx, nowY)
                    )
                }
            }

            // ==========================================
            // 3. フォーカス枠 (Focused Program Overlay)
            // ==========================================
            if (state.currentFocusedProgram != null && isGridFocused) {
                val fx = config.twPx + curX + animValues.animX
                val fy = config.hhAreaPx + curY + animValues.animY
                val fh = animValues.animH

                clipRect(
                    left = 0f,
                    top = config.hhAreaPx,
                    right = size.width,
                    bottom = size.height
                ) {
                    val p = state.currentFocusedProgram!!
                    val reserve = reserveMap[p.id]
                    val isPartial =
                        reserve != null && (reserve.recordingAvailability == "Partial" || reserve.recordingAvailability == "Partially")
                    val isDuplicated =
                        reserve != null && (reserve.recordingAvailability == "None" || reserve.recordingAvailability.equals(
                            "unavailable",
                            ignoreCase = true
                        ))

                    // ★ 最適化: 毎フレームの OffsetDateTime.parse を 1 件メモに置換
                    val endTimeMs = focusProgramEndMs(p.end_time)
                    val isPast = endTimeMs > 0 && endTimeMs < nowMs
                    val isEmpty = p.title == "（番組情報なし）"

                    val opaqueBase = if (isDarkTheme) Color(0xFF1A1A1A) else Color.White
                    val bgColor = when {
                        isPartial -> config.colorReserveBorderPartial.copy(alpha = 0.2f)
                            .compositeOver(opaqueBase)

                        isDuplicated -> config.colorReserveBgDuplicated.compositeOver(opaqueBase)
                        isEmpty -> config.colorProgramEmpty.compositeOver(opaqueBase)
                        isPast -> config.colorProgramPast.compositeOver(opaqueBase)
                        else -> config.colorProgramNormal.compositeOver(opaqueBase)
                    }

                    if (!isEmpty) {
                        val majorGenre = p.genres?.firstOrNull()?.major
                        val genreColor = EpgUtils.getGenreColor(majorGenre)
                        val variant = when {
                            isPartial -> CellBgVariant.PARTIAL
                            isDuplicated -> CellBgVariant.DUPLICATED
                            isPast -> CellBgVariant.PAST
                            else -> CellBgVariant.NORMAL
                        }
                        val gradientBrush = getOrCreateGenreBrush(
                            majorGenre = majorGenre,
                            genreColor = genreColor,
                            bgColor = bgColor,
                            isPast = isPast,
                            isDarkTheme = isDarkTheme,
                            variant = variant,
                            isFocusedOverlay = true,
                        )

                        translate(left = fx) {
                            drawRect(
                                brush = gradientBrush,
                                topLeft = Offset(1f, fy + 1f),
                                size = Size((config.cwPx - 2f).coerceAtLeast(0f), (fh - 2f).coerceAtLeast(0f))
                            )
                            drawRect(
                                color = genreColor,
                                topLeft = Offset(1f, fy + 1f),
                                size = Size(6f, (fh - 2f).coerceAtLeast(0f))
                            )
                        }
                    } else {
                        drawRect(
                            color = bgColor,
                            topLeft = Offset(fx + 1f, fy + 1f),
                            size = Size(config.cwPx - 2f, (fh - 2f).coerceAtLeast(0f))
                        )
                    }

                    val shadowColor = if (isDarkTheme) config.colorFocusBorder else Color.Black
                    for (i in 6 downTo 1) {
                        val alpha = if (isDarkTheme) (0.5f - (i * 0.08f)).coerceIn(
                            0f,
                            1f
                        ) else (0.25f - (i * 0.04f)).coerceIn(0f, 1f)
                        drawRoundRect(
                            color = shadowColor.copy(alpha = alpha),
                            topLeft = Offset(fx - i * 1.5f, fy - i * 1.5f),
                            size = Size(config.cwPx + i * 3f, fh + i * 3f),
                            cornerRadius = CornerRadius(6f),
                            style = Stroke(width = 3f)
                        )
                    }

                    val iconSize = 12.sp.toPx()
                    val iconPadding = 2.dp.toPx()
                    val iconOffset = if (reserve != null) iconSize + iconPadding else 0f

                    val titleColor =
                        if (isPast || isEmpty) config.colorTextPast else config.colorTextPrimary
                    val cacheKeyF = p.id + "f"

                    val titleLayout = state.textLayoutCache.getOrPut(cacheKeyF) {
                        textMeasurer.measure(
                            text = p.title,
                            style = config.styleTitle.copy(color = titleColor),
                            constraints = Constraints(
                                maxWidth = (config.cwPx - 20f - iconOffset).toInt().coerceAtLeast(0)
                            )
                        )
                    }
                    val titleH = titleLayout.size.height.toFloat()

                    var descLayout: TextLayoutResult? = null
                    if (!isEmpty && !p.description.isNullOrBlank()) {
                        val descColor =
                            if (isPast) config.colorTextPast else config.colorTextSecondary
                        val descCacheKey = p.id + "fd"
                        descLayout = state.textLayoutCache.getOrPut(descCacheKey) {
                            textMeasurer.measure(
                                text = p.description ?: "",
                                style = config.styleDesc.copy(color = descColor),
                                constraints = Constraints(
                                    maxWidth = (config.cwPx - 20f).toInt(),
                                    maxHeight = (fh - titleH - 25f).toInt().coerceAtLeast(0)
                                ),
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    val textTotalH =
                        titleH + if (descLayout != null) descLayout.size.height + 4f else 0f
                    val baseShiftY = maxOf(0f, config.hhAreaPx - fy)
                    val maxShiftY = maxOf(0f, fh - 16f - textTotalH)
                    val shiftY = minOf(baseShiftY, maxShiftY)
                    val titleY = fy + 8f + shiftY

                    if (reserve != null) {
                        val iconY = titleY + (titleH - iconSize) / 2
                        if (reserve.isRecordingInProgress) {
                            drawCircle(
                                color = Color(0xFFE53935),
                                radius = iconSize / 2,
                                center = Offset(fx + 10f + iconSize / 2, iconY + iconSize / 2)
                            )
                        } else {
                            val clockColor =
                                if (isPartial) config.colorReserveBorderPartial else Color.Red
                            translate(left = fx + 10f, top = iconY) {
                                with(clockPainter) {
                                    draw(
                                        size = Size(iconSize, iconSize),
                                        colorFilter = ColorFilter.tint(clockColor)
                                    )
                                }
                            }
                        }
                    }

                    drawText(titleLayout, topLeft = Offset(fx + 10f + iconOffset, titleY))
                    if (descLayout != null) drawText(
                        descLayout,
                        topLeft = Offset(fx + 10f, titleY + titleH + 4f)
                    )

                    if (reserve != null) {
                        val borderColor =
                            if (isPartial) config.colorReserveBorderPartial else config.colorReserveBorder
                        drawRoundRect(
                            color = borderColor,
                            topLeft = Offset(fx + 2f, fy + 2f),
                            size = Size(config.cwPx - 4f, (fh - 4f).coerceAtLeast(0f)),
                            cornerRadius = CornerRadius(4f),
                            style = Stroke(width = 5f, pathEffect = reserveDashEffect)
                        )
                    }

                    drawRoundRect(
                        config.colorFocusBorder,
                        Offset(fx - 1f, fy - 1f),
                        Size(config.cwPx + 2f, fh + 2f),
                        CornerRadius(4f),
                        Stroke(4f)
                    )
                }
            }

            // ==========================================
            // 4. 左側の時間軸 (Time Axis)
            // ==========================================
            clipRect(left = 0f, top = config.hhAreaPx, right = config.twPx, bottom = size.height) {
                val totalHours = 24 * 14
                val startHour = (-curY / config.hhPx).toInt().coerceAtLeast(0)
                val endHour = ((-curY + size.height - config.hhAreaPx) / config.hhPx).toInt()
                    .coerceAtMost(totalHours)

                for (h in startHour..endHour) {
                    val fy = config.hhAreaPx + curY + (h * config.hhPx)
                    val hour = (state.baseTime.hour + h) % 24

                    val bgColor = when (hour) {
                        in 4..10 -> config.colorTimeHourEven
                        in 11..17 -> config.colorTimeHourOdd
                        else -> config.colorTimeHourNight
                    }
                    drawRect(bgColor, Offset(0f, fy), Size(config.twPx, config.hhPx))

                    // ★ 修正: timeFormat の設定に応じて描画を出し分ける
                    if (timeFormat == "12H") {
                        // 12時間表記 (AM/PM 付き)
                        val displayHour = if (hour == 0) 12 else if (hour > 12) hour - 12 else hour
                        val amPmText = if (hour < 12) "AM" else "PM"
                        val amPmLayout = state.textLayoutCache.getOrPut("axis:$timeFormat:ampm:$amPmText") {
                            textMeasurer.measure(amPmText, config.styleAmPm)
                        }
                        val hourText = displayHour.toString()
                        val hourLayout = state.textLayoutCache.getOrPut("axis:$timeFormat:hour:$hourText") {
                            textMeasurer.measure(hourText, config.styleTime)
                        }

                        val startY =
                            fy + (config.hhPx - (amPmLayout.size.height + hourLayout.size.height + 2f)) / 2
                        drawText(
                            amPmLayout,
                            topLeft = Offset((config.twPx - amPmLayout.size.width) / 2, startY)
                        )
                        drawText(
                            hourLayout,
                            topLeft = Offset(
                                (config.twPx - hourLayout.size.width) / 2,
                                startY + amPmLayout.size.height + 2f
                            )
                        )
                    } else {
                        // 24/28時間表記 (28H は午前0〜3時を前日の24〜27時として表示)
                        val displayHour = if (timeFormat == "28H" && hour < 4) hour + 24 else hour
                        val hourText = displayHour.toString()
                        val hourLayout = state.textLayoutCache.getOrPut("axis:$timeFormat:hour:$hourText") {
                            textMeasurer.measure(hourText, config.styleTime)
                        }
                        val startY = fy + (config.hhPx - hourLayout.size.height) / 2
                        drawText(
                            hourLayout,
                            topLeft = Offset((config.twPx - hourLayout.size.width) / 2, startY)
                        )
                    }

                    drawLine(config.colorGridLine, Offset(0f, fy), Offset(config.twPx, fy), 3f)
                }
            }

            // ==========================================
            // 5. 上部のチャンネルヘッダー (Channel Header)
            // ==========================================
            clipRect(left = config.twPx, top = 0f, right = size.width, bottom = config.hhAreaPx) {
                drawRect(
                    config.colorHeaderBg,
                    Offset(config.twPx, 0f),
                    Size(size.width, config.hhAreaPx)
                )
                val startCol = ((-curX) / config.cwPx).toInt().coerceAtLeast(0)
                val endCol = ((-curX + size.width - config.twPx) / config.cwPx).toInt()
                    .coerceAtMost(state.uiChannels.lastIndex)

                if (startCol <= endCol && state.uiChannels.isNotEmpty()) {
                    for (c in startCol..endCol) {
                        val wrapper = state.uiChannels[c].wrapper
                        val x = config.twPx + curX + (c * config.cwPx)
                        val logoW = 30.sp.toPx()
                        val logoH = 18.sp.toPx()

                        val channelNumber = if (wrapper.channel.type.equals("IPTV", ignoreCase = true)) ""
                            else wrapper.channel.channel_number
                        val numLayout = state.textLayoutCache.getOrPut("header:num:${wrapper.channel.id}:$channelNumber") {
                            textMeasurer.measure(channelNumber, config.styleChNum)
                        }
                        val numberWidth = if (channelNumber.isBlank()) 0f else 6f + numLayout.size.width
                        val startX = x + (config.cwPx - (logoW + numberWidth)) / 2

                        if (c < logoPainters.size) {
                            val painter = logoPainters[c]
                            translate(startX, 6f) {
                                val srcSize = painter.intrinsicSize
                                if (srcSize.isSpecified && srcSize.width > 0 && srcSize.height > 0) {
                                    val sc = maxOf(logoW / srcSize.width, logoH / srcSize.height)
                                    clipRect(0f, 0f, logoW, logoH) {
                                        translate(
                                            (logoW - srcSize.width * sc) / 2,
                                            (logoH - srcSize.height * sc) / 2
                                        ) {
                                            with(painter) {
                                                draw(
                                                    Size(
                                                        srcSize.width * sc,
                                                        srcSize.height * sc
                                                    )
                                                )
                                            }
                                        }
                                    }
                                } else {
                                    with(painter) { draw(Size(logoW, logoH)) }
                                }
                            }
                        }

                        if (channelNumber.isNotBlank()) drawText(
                            numLayout,
                            topLeft = Offset(
                                startX + logoW + 6f,
                                6f + (logoH - numLayout.size.height) / 2
                            )
                        )
                        val nameMaxWidth = (config.cwPx - 16f).toInt()
                        val nameLayout = state.textLayoutCache.getOrPut(
                            "header:name:${wrapper.channel.id}:$nameMaxWidth:${wrapper.channel.name}"
                        ) {
                            textMeasurer.measure(
                                wrapper.channel.name,
                                config.styleChName,
                                overflow = TextOverflow.Ellipsis,
                                constraints = Constraints(maxWidth = nameMaxWidth)
                            )
                        }
                        drawText(
                            nameLayout,
                            topLeft = Offset(
                                x + (config.cwPx - nameLayout.size.width) / 2,
                                6f + logoH + 2f
                            )
                        )
                        if (wrapper.channel.has_paid_program) {
                            val paidLayout = state.textLayoutCache.getOrPut("header:paid_badge:$paidLabel") {
                                textMeasurer.measure(
                                    paidLabel,
                                    config.styleChNum.copy(color = Color(0xFFFCD34D))
                                )
                            }
                            val padX = 8f
                            val padY = 3f
                            val bw = paidLayout.size.width + padX * 2
                            val bh = paidLayout.size.height + padY * 2
                            val bx = x + config.cwPx - bw - 6f
                            val by = 6f
                            drawRoundRect(
                                color = Color(0x40F59E0B),
                                topLeft = Offset(bx, by),
                                size = Size(bw, bh),
                                cornerRadius = CornerRadius(6f, 6f)
                            )
                            drawText(paidLayout, topLeft = Offset(bx + padX, by + padY))
                        }
                        drawLine(
                            config.colorGridLine,
                            Offset(x, 0f),
                            Offset(x, config.hhAreaPx),
                            strokeWidth = 2f
                        )
                    }
                }
            }

            // ==========================================
            // 6. 左上隅の固定ラベル (Top-Left Date Area)
            // ==========================================
            drawRect(config.colorBg, Offset.Zero, Size(config.twPx, config.hhAreaPx))

            val disp =
                state.baseTime.plusMinutes((-curY / config.hhPx * 60).toLong().coerceAtLeast(0))
            val dateStr = "${disp.monthValue}/${disp.dayOfMonth}"
            val dayStr = "(${disp.dayOfWeek.getDisplayName(JavaTextStyle.SHORT, Locale.JAPANESE)})"

            val dayColor = when (disp.dayOfWeek.value) {
                7 -> Color(0xFFFF5252); 6 -> Color(0xFF448AFF); else -> config.colorTextPrimary
            }

            val dateLayout = state.textLayoutCache.getOrPut("date:$dateStr:$dayStr") {
                textMeasurer.measure(
                    text = AnnotatedString(
                        text = "$dateStr\n$dayStr",
                        spanStyles = listOf(
                            AnnotatedString.Range(
                                SpanStyle(
                                    color = config.colorTextPrimary,
                                    fontSize = 11.sp
                                ), 0, dateStr.length
                            ),
                            AnnotatedString.Range(
                                SpanStyle(color = dayColor, fontSize = 11.sp),
                                dateStr.length + 1,
                                dateStr.length + 1 + dayStr.length
                            )
                        )
                    ),
                    style = config.styleDateLabel.copy(
                        textAlign = TextAlign.Center,
                        lineHeight = 14.sp
                    ),
                    constraints = Constraints(maxWidth = config.twPx.toInt())
                )
            }
            drawText(
                dateLayout,
                topLeft = Offset(
                    (config.twPx - dateLayout.size.width) / 2,
                    (config.hhAreaPx - dateLayout.size.height) / 2
                )
            )

            drawLine(
                config.colorGridLine,
                Offset(config.twPx, 0f),
                Offset(config.twPx, size.height),
                strokeWidth = 4f
            )
            drawLine(
                config.colorGridLine,
                Offset(0f, config.hhAreaPx),
                Offset(size.width, config.hhAreaPx),
                strokeWidth = 4f
            )
        }
    }
}
