package com.beeregg2001.komorebi.ui.video.smb

import android.content.Context
import android.graphics.Bitmap
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import android.view.SurfaceView
import android.view.TextureView
import android.view.View
import android.view.ViewGroup
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import kotlin.coroutines.resume

object SmbThumbnailCapturer {
    private const val THUMB_WIDTH = 320
    private const val THUMB_HEIGHT = 180

    fun cacheFileFor(context: Context, smbPath: String): File {
        val dir = File(context.cacheDir, "smb_thumbs").apply { mkdirs() }
        val digest = MessageDigest.getInstance("SHA-256").digest(smbPath.toByteArray())
        val hex = digest.joinToString("") { "%02x".format(it) }.take(24)
        return File(dir, "$hex.jpg")
    }

    fun validCachedFileFor(context: Context, smbPath: String): File? {
        val file = cacheFileFor(context, smbPath)
        if (!file.exists() || file.length() <= 0L) return null
        val decoded = runCatching { android.graphics.BitmapFactory.decodeFile(file.absolutePath) }.getOrNull()
            ?: return null
        val uniform = isMostlyUniformFrame(decoded)
        decoded.recycle()
        return if (uniform) null else file
    }

    suspend fun captureFromView(
        context: Context,
        rootView: View,
        smbPath: String,
    ): String? {
        val targetFile = cacheFileFor(context, smbPath)
        if (validCachedFileFor(context, smbPath) != null) {
            return targetFile.absolutePath
        }

        val textureView = findViewOfType(rootView, TextureView::class.java)
        if (textureView != null && textureView.isAvailable) {
            val bitmap = withContext(Dispatchers.Main) {
                runCatching { textureView.getBitmap(THUMB_WIDTH, THUMB_HEIGHT) }.getOrNull()
            }
            if (bitmap != null) {
                return saveBitmap(bitmap, targetFile)
            }
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val surfaceView = findViewOfType(rootView, SurfaceView::class.java)
            if (surfaceView != null && surfaceView.holder.surface.isValid) {
                val bitmap = captureSurfaceView(surfaceView)
                if (bitmap != null) {
                    if (isMostlyUniformFrame(bitmap)) {
                        bitmap.recycle()
                        return null
                    }
                    return saveBitmap(bitmap, targetFile)
                }
            }
        }
        return null
    }

    private fun isMostlyUniformFrame(bitmap: Bitmap): Boolean {
        val w = bitmap.width
        val h = bitmap.height
        if (w <= 0 || h <= 0) return true
        var sum = 0.0
        var sumSq = 0.0
        var count = 0
        val stepX = (w / 16).coerceAtLeast(1)
        val stepY = (h / 9).coerceAtLeast(1)
        var y = stepY / 2
        while (y < h) {
            var x = stepX / 2
            while (x < w) {
                val pixel = bitmap.getPixel(x, y)
                val r = (pixel shr 16) and 0xFF
                val g = (pixel shr 8) and 0xFF
                val b = pixel and 0xFF
                val luma = 0.299 * r + 0.587 * g + 0.114 * b
                sum += luma
                sumSq += luma * luma
                count++
                x += stepX
            }
            y += stepY
        }
        if (count == 0) return true
        val mean = sum / count
        val variance = (sumSq / count) - (mean * mean)
        return mean < 18.0 || mean > 238.0 || variance < 120.0
    }

    private suspend fun captureSurfaceView(surfaceView: SurfaceView): Bitmap? =
        withContext(Dispatchers.Main) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return@withContext null
            suspendCancellableCoroutine { cont ->
                val bitmap = Bitmap.createBitmap(THUMB_WIDTH, THUMB_HEIGHT, Bitmap.Config.ARGB_8888)
                runCatching {
                    PixelCopy.request(
                        surfaceView,
                        bitmap,
                        { result ->
                            if (cont.isActive) {
                                if (result == PixelCopy.SUCCESS) {
                                    cont.resume(bitmap)
                                } else {
                                    bitmap.recycle()
                                    cont.resume(null)
                                }
                            }
                        },
                        Handler(Looper.getMainLooper()),
                    )
                }.onFailure {
                    bitmap.recycle()
                    if (cont.isActive) cont.resume(null)
                }
            }
        }

    private suspend fun saveBitmap(bitmap: Bitmap, targetFile: File): String? =
        withContext(Dispatchers.IO) {
            runCatching {
                FileOutputStream(targetFile).use { out ->
                    bitmap.compress(Bitmap.CompressFormat.JPEG, 82, out)
                }
                targetFile.absolutePath
            }.getOrNull().also {
                bitmap.recycle()
            }
        }

    private fun <T : View> findViewOfType(root: View, clazz: Class<T>): T? {
        if (clazz.isInstance(root)) return clazz.cast(root)
        if (root is ViewGroup) {
            for (i in 0 until root.childCount) {
                val found = findViewOfType(root.getChildAt(i), clazz)
                if (found != null) return found
            }
        }
        return null
    }
}
