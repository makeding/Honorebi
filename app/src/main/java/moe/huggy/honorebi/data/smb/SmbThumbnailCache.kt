package moe.huggy.honorebi.data.smb

import android.content.Context
import java.io.File
import java.security.MessageDigest

object SmbThumbnailCache {
    fun cacheFileFor(context: Context, smbPath: String): File {
        val dir = File(context.cacheDir, "smb_thumbs").apply { mkdirs() }
        val digest = MessageDigest.getInstance("SHA-256").digest(smbPath.toByteArray())
        val hex = digest.joinToString("") { "%02x".format(it) }.take(24)
        return File(dir, "$hex.jpg")
    }
}
