package com.beeregg2001.komorebi.ui.subtitle

import com.beeregg2001.komorebi.media.subtitle.NativeCaptionRegion
import com.beeregg2001.komorebi.media.subtitle.SubtitleFontFiles

import java.io.File
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.Player
import com.beeregg2001.komorebi.NativeLib
import com.beeregg2001.komorebi.ui.video.smb.subtitle.SmbSubtitleStyle
import com.beeregg2001.komorebi.ui.video.smb.subtitle.rememberSystemCaptionStyle

private class AssSubtitleView(context: Context, val player: Player, private val render: (Bitmap, Long, List<Rect>, Float) -> Unit) : View(context) {
    private val listener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) { invalidate() }
        override fun onPositionDiscontinuity(oldPosition: Player.PositionInfo, newPosition: Player.PositionInfo, reason: Int) { invalidate() }
        override fun onVideoSizeChanged(videoSize: androidx.media3.common.VideoSize) { invalidate() }
    }
    var shiftMs: Long = 0
    var obstacles: List<Rect> = emptyList()
    var progress: Float = 0f
    private var bitmap: Bitmap? = null

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        player.addListener(listener)
    }

    override fun onDetachedFromWindow() {
        player.removeListener(listener)
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val size = player.videoSize
        val aspect = if (size.width > 0 && size.height > 0)
            size.width.toFloat() * size.pixelWidthHeightRatio / size.height else width.toFloat() / height
        val videoWidth = minOf(width, (height * aspect).toInt())
        val videoHeight = minOf(height, (width / aspect).toInt())
        if (videoWidth <= 0 || videoHeight <= 0) return
        if (bitmap?.width != videoWidth || bitmap?.height != videoHeight) {
            bitmap = Bitmap.createBitmap(videoWidth, videoHeight, Bitmap.Config.ARGB_8888)
        }
        val x = (width - videoWidth) / 2f
        val y = (height - videoHeight) / 2f
        bitmap?.let {
            render(it, player.currentPosition - shiftMs,
                obstacles.map { obstacle -> obstacle.translate(Offset(-x, -y)) }, progress)
            canvas.drawBitmap(it, x, y, null)
        }
        if (player.isPlaying) postInvalidateDelayed(33)
    }
}

@Composable
fun AssSubtitleOverlay(data: ByteArray, player: Player, shiftMs: Long, fontScale: Float, style: SmbSubtitleStyle, obstacles: List<Rect>, progress: Float, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val native = remember { NativeLib() }
    val handle = remember(data) {
        native.openAssRenderer(selectAssDefaultFontPath(context)).also {
            native.setAssData(it, data)
        }
    }
    DisposableEffect(handle) {
        onDispose { native.closeAssRenderer(handle) }
    }
    val system = if (style == SmbSubtitleStyle.SYSTEM) rememberSystemCaptionStyle() else null
    val styleMode = assStyleMode(style, system?.enabled == true, system?.edgeType)
    val scale = fontScale * style.fontScale * (system?.takeIf { it.enabled }?.fontScale ?: 1f)
    LaunchedEffect(handle, scale, styleMode) { native.setAssStyle(handle, scale, styleMode) }
    var origin by remember { mutableStateOf(Offset.Zero) }
    key(handle, player) {
        AndroidView(
            modifier = modifier.onGloballyPositioned { origin = it.positionInRoot() },
            factory = { AssSubtitleView(it, player) { bitmap, position, rects, amount ->
                renderAssFrame(native, handle, bitmap, position, rects, amount)
            } },
            update = {
                it.shiftMs = shiftMs
                it.obstacles = obstacles.map { rect -> rect.translate(-origin) }
                it.progress = progress
                it.invalidate()
            },
        )
    }
}

@Composable
fun AssEmbeddedSubtitleOverlay(controller: AssTrackController, player: Player, fontScale: Float, style: SmbSubtitleStyle, obstacles: List<Rect>, progress: Float, modifier: Modifier = Modifier) {
    val system = if (style == SmbSubtitleStyle.SYSTEM) rememberSystemCaptionStyle() else null
    val styleMode = assStyleMode(style, system?.enabled == true, system?.edgeType)
    val scale = fontScale * style.fontScale * (system?.takeIf { it.enabled }?.fontScale ?: 1f)
    val revision by controller.revision.collectAsStateWithLifecycle()
    LaunchedEffect(controller, scale, styleMode) { controller.style(scale, styleMode) }
    var origin by remember { mutableStateOf(Offset.Zero) }
    key(controller, player) { AndroidView(
        modifier = modifier.onGloballyPositioned { origin = it.positionInRoot() },
        factory = { AssSubtitleView(it, player, controller::render) },
        update = {
            revision
            it.obstacles = obstacles.map { rect -> rect.translate(-origin) }
            it.progress = progress
            it.invalidate()
        },
    ) }
}

private fun assStyleMode(style: SmbSubtitleStyle, systemEnabled: Boolean, edgeType: Int?): Int = when (style) {
    SmbSubtitleStyle.PLAIN -> 0
    SmbSubtitleStyle.OUTLINE -> 1
    SmbSubtitleStyle.ARIB -> 3
    SmbSubtitleStyle.BOX -> 4
    SmbSubtitleStyle.SYSTEM -> if (!systemEnabled) 0 else when (edgeType) {
        android.view.accessibility.CaptioningManager.CaptionStyle.EDGE_TYPE_OUTLINE -> 1
        android.view.accessibility.CaptioningManager.CaptionStyle.EDGE_TYPE_DROP_SHADOW -> 2
        else -> 0
    }
}

private val ASS_SYSTEM_FONT_CANDIDATES = listOf(
    "/system/fonts/NotoSansCJK-Regular.ttc",
    "/system/fonts/NotoSansCJK-Regular.otf",
    "/system/fonts/NotoSansCJK-Regular.ttf",
    "/system/fonts/DroidSansFallback.ttf",
)

internal fun selectAssDefaultFontPath(
    candidates: List<String> = ASS_SYSTEM_FONT_CANDIDATES,
    canRead: (String) -> Boolean = { File(it).canRead() },
    fallback: () -> String,
): String = candidates.firstOrNull(canRead) ?: fallback()

internal fun selectAssDefaultFontPath(context: Context): String =
    selectAssDefaultFontPath(
        fallback = { SubtitleFontFiles.installFont(context, SubtitleFontFiles.DEFAULT_ID) },
    )

internal fun renderAssFrame(native: NativeLib, handle: Long, bitmap: Bitmap, positionMs: Long, obstacles: List<Rect>, progress: Float) {
    val bounds = native.assRegions(handle, bitmap.width, bitmap.height, positionMs)
    val offsets = assAvoidanceOffsets(bounds, obstacles, progress)
    native.renderAss(handle, bitmap, positionMs, offsets)
}

internal fun assAvoidanceOffsets(bounds: IntArray, obstacles: List<Rect>, progress: Float): IntArray {
    if (obstacles.isEmpty() || progress <= 0f) return IntArray(bounds.size / 4)
    val regions = bounds.toList().chunked(4).map { (x, y, width, height) ->
        NativeCaptionRegion(x, y, width, height)
    }
    val parents = IntArray(regions.size) { it }
    fun root(index: Int): Int {
        var i = index
        while (parents[i] != i) i = parents[i]
        return i
    }
    for (a in regions.indices) for (b in 0 until a) {
        val first = regions[a]
        val second = regions[b]
        val verticalOverlap = first.y < second.y + second.height && second.y < first.y + first.height
        val gap = maxOf(first.x, second.x) - minOf(first.x + first.width, second.x + second.width)
        if (verticalOverlap && gap <= minOf(first.height, second.height) / 2) {
            parents[root(a)] = root(b)
        }
    }
    val groups = regions.indices.groupBy(::root)
    val keys = groups.keys.toList()
    val grouped = keys.map { key ->
        val members = groups.getValue(key).map(regions::get)
        val left = members.minOf { it.x }
        val top = members.minOf { it.y }
        val right = members.maxOf { it.x + it.width }
        val bottom = members.maxOf { it.y + it.height }
        listOf(NativeCaptionRegion(left, top, right - left, bottom - top))
    }
    val shifts = calculateCaptionObstacleOffsets(grouped, obstacles)
        .map { (it.single() * progress.coerceIn(0f, 1f)).toInt() }
    val byRoot = keys.zip(shifts).toMap()
    return IntArray(regions.size) { byRoot.getValue(root(it)) }
}
