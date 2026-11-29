package com.beeregg2001.komorebi.ui.live

import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import android.view.SurfaceView
import android.view.View
import android.view.ViewGroup
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PauseCircleOutline
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import kotlin.math.roundToInt

private const val STANDBY_SNAPSHOT_MAX_WIDTH = 1280
private const val STANDBY_SNAPSHOT_MAX_HEIGHT = 720
private const val STANDBY_SNAPSHOT_TIMEOUT_MS = 120L

/** Recursively finds a [SurfaceView] inside a view hierarchy (e.g., PlayerView or TvView). */
internal fun findSurfaceView(view: View?): SurfaceView? {
    if (view == null) return null
    if (view is SurfaceView) return view
    if (view is ViewGroup) {
        for (i in 0 until view.childCount) {
            findSurfaceView(view.getChildAt(i))?.let { return it }
        }
    }
    return null
}

/**
 * Attempts to copy the current frame from [surfaceView] before standby teardown.
 * Always invokes [onComplete] on the main thread at most once within [STANDBY_SNAPSHOT_TIMEOUT_MS].
 */
internal fun captureSurfaceSnapshotForStandby(
    surfaceView: SurfaceView?,
    onComplete: (Bitmap?) -> Unit,
) {
    if (surfaceView == null ||
        surfaceView.holder.surface?.isValid != true ||
        surfaceView.width <= 0 ||
        surfaceView.height <= 0
    ) {
        onComplete(null)
        return
    }

    val scale = minOf(
        1f,
        STANDBY_SNAPSHOT_MAX_WIDTH.toFloat() / surfaceView.width,
        STANDBY_SNAPSHOT_MAX_HEIGHT.toFloat() / surfaceView.height,
    )
    val targetWidth = (surfaceView.width * scale).roundToInt().coerceAtLeast(1)
    val targetHeight = (surfaceView.height * scale).roundToInt().coerceAtLeast(1)
    val bitmap = runCatching {
        Bitmap.createBitmap(targetWidth, targetHeight, Bitmap.Config.ARGB_8888)
    }.getOrNull() ?: run {
        onComplete(null)
        return
    }

    val handler = Handler(Looper.getMainLooper())
    var completed = false
    val timeoutRunnable = Runnable {
        if (!completed) {
            completed = true
            if (!bitmap.isRecycled) bitmap.recycle()
            onComplete(null)
        }
    }
    handler.postDelayed(timeoutRunnable, STANDBY_SNAPSHOT_TIMEOUT_MS)

    runCatching {
        PixelCopy.request(
            surfaceView,
            bitmap,
            { copyResult ->
                handler.removeCallbacks(timeoutRunnable)
                if (completed) {
                    if (!bitmap.isRecycled) bitmap.recycle()
                    return@request
                }
                completed = true
                if (copyResult == PixelCopy.SUCCESS) {
                    onComplete(bitmap)
                } else {
                    if (!bitmap.isRecycled) bitmap.recycle()
                    onComplete(null)
                }
            },
            handler,
        )
    }.onFailure {
        handler.removeCallbacks(timeoutRunnable)
        if (!completed) {
            completed = true
            if (!bitmap.isRecycled) bitmap.recycle()
            onComplete(null)
        }
    }
}

/** Fullscreen standby-paused overlay with optional last-frame backdrop and clear resume prompt. */
@Composable
internal fun StandbyPausedOverlay(
    snapshot: Bitmap?,
    channelName: String,
    programTitle: String?,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .testTag("standby-paused-overlay"),
        contentAlignment = Alignment.Center,
    ) {
        if (snapshot != null && !snapshot.isRecycled) {
            Image(
                bitmap = snapshot.asImageBitmap(),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.58f)),
            )
        } else {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0xFF0E1117)),
            )
        }

        Surface(
            shape = RoundedCornerShape(16.dp),
            color = Color(0xFF171B24).copy(alpha = 0.90f),
            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.16f)),
            modifier = Modifier
                .padding(horizontal = 32.dp)
                .widthIn(min = 340.dp, max = 560.dp),
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 32.dp, vertical = 28.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Icon(
                    imageVector = Icons.Default.PauseCircleOutline,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(48.dp),
                )
                Spacer(Modifier.height(14.dp))
                Text(
                    text = "待機中のため一時停止中",
                    color = Color.White,
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                )
                if (channelName.isNotBlank()) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = channelName,
                        color = Color.White.copy(alpha = 0.85f),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center,
                    )
                }
                if (!programTitle.isNullOrBlank()) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = programTitle,
                        color = Color.White.copy(alpha = 0.68f),
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center,
                    )
                }
                Spacer(Modifier.height(18.dp))
                Row(
                    modifier = Modifier
                        .background(
                            color = Color.White.copy(alpha = 0.12f),
                            shape = RoundedCornerShape(999.dp),
                        )
                        .padding(horizontal = 18.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "決定キーで視聴を再開",
                        color = Color.White,
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        }
    }
}
