package com.beeregg2001.komorebi.util

import android.graphics.Bitmap
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import android.view.SurfaceView
import android.view.View
import androidx.annotation.RequiresApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import kotlin.coroutines.resume

object CaptureFrameHelper {
    fun findVideoSurfaceView(root: View?): SurfaceView? {
        if (root == null) return null
        if (root is SurfaceView && root.width > 0 && root.height > 0) return root
        if (root is android.view.ViewGroup) {
            for (i in 0 until root.childCount) {
                findVideoSurfaceView(root.getChildAt(i))?.let { return it }
            }
        }
        return null
    }

    @RequiresApi(Build.VERSION_CODES.O)
    suspend fun captureJpeg(surfaceView: SurfaceView?, fallbackView: View? = null): ByteArray? {
        val bitmap = when {
            surfaceView != null && surfaceView.width > 0 && surfaceView.height > 0 &&
                surfaceView.holder.surface.isValid -> {
                val bmp = Bitmap.createBitmap(surfaceView.width, surfaceView.height, Bitmap.Config.ARGB_8888)
                val ok = suspendCancellableCoroutine { cont ->
                    PixelCopy.request(
                        surfaceView,
                        bmp,
                        { result -> if (cont.isActive) cont.resume(result == PixelCopy.SUCCESS) },
                        Handler(Looper.getMainLooper()),
                    )
                }
                if (ok) bmp else { bmp.recycle(); null }
            }
            fallbackView != null && fallbackView.width > 0 && fallbackView.height > 0 -> {
                runCatching {
                    val bmp = Bitmap.createBitmap(fallbackView.width, fallbackView.height, Bitmap.Config.ARGB_8888)
                    val canvas = android.graphics.Canvas(bmp)
                    fallbackView.draw(canvas)
                    bmp
                }.getOrNull()
            }
            else -> null
        } ?: return null

        return withContext(Dispatchers.Default) {
            try {
                ByteArrayOutputStream().use { out ->
                    bitmap.compress(Bitmap.CompressFormat.JPEG, 92, out)
                    out.toByteArray()
                }
            } finally {
                bitmap.recycle()
            }
        }
    }
}
