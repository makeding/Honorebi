package com.beeregg2001.komorebi.ui.video.smb

import com.beeregg2001.komorebi.ui.video.smb.player.SmbContextBuilder
import com.beeregg2001.komorebi.viewmodel.SmbServer
import jcifs.smb.SmbFile
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.FileNotFoundException
import javax.inject.Inject

/** Directory transport shared by browsing and recursive searches. */
open class SmbDirectoryReader @Inject constructor() {
    open suspend fun read(path: String, servers: List<SmbServer>): List<SmbItem> = withContext(Dispatchers.IO) {
        val server = servers.find {
            val host = it.ip.substringBefore('/')
            val port = it.port.ifEmpty { "445" }
            path.startsWith("smb://$host:$port/") || path.startsWith("smb://$host/")
        }
        val context = SmbContextBuilder.build(server?.user.orEmpty(), server?.password.orEmpty())
        try {
            SmbFile(path, context).use { directory ->
                if (!directory.exists()) throw FileNotFoundException()
                val rawItems = directory.listFiles().orEmpty().mapNotNull { child ->
                    child.use {
                        try {
                            val rawName = child.name
                            if (rawName.startsWith('.')) null else SmbItem(
                                name = rawName.replace("/", ""),
                                path = child.url.toString(),
                                isDirectory = child.isDirectory,
                                size = runCatching { child.length() }.getOrDefault(0L),
                                lastModified = runCatching { child.lastModified() }.getOrDefault(0L),
                            )
                        } catch (e: CancellationException) {
                            throw e
                        } catch (_: Exception) {
                            null
                        }
                    }
                }.distinctBy { it.path }
                attachSiblingThumbnails(rawItems)
            }
        } finally {
            context.close()
        }
    }

    companion object {
        private val THUMBNAIL_EXTENSION_PRIORITY = listOf("jpg", "jpeg", "webp", "png")

        /**
         * Associates same-directory image files (`.jpg`, `.jpeg`, `.webp`, `.png`) as thumbnails
         * for sibling videos (matching either `<fullFileName>.<ext>` or `<stem>.<ext>`) and
         * sibling directories (matching `<dirName>.<ext>`).
         */
        internal fun attachSiblingThumbnails(items: List<SmbItem>): List<SmbItem> {
            if (items.size < 2) return items

            // Map lowercased base name -> (priority, path)
            val bestThumbByKey = HashMap<String, Pair<Int, String>>()
            for (item in items) {
                if (item.isDirectory) continue
                val dotIndex = item.name.lastIndexOf('.')
                if (dotIndex <= 0 || dotIndex == item.name.lastIndex) continue
                val ext = item.name.substring(dotIndex + 1).lowercase()
                val priority = THUMBNAIL_EXTENSION_PRIORITY.indexOf(ext)
                if (priority < 0) continue

                val key = item.name.substring(0, dotIndex).lowercase()
                val existing = bestThumbByKey[key]
                if (existing == null || priority < existing.first) {
                    bestThumbByKey[key] = priority to item.path
                }
            }

            if (bestThumbByKey.isEmpty()) return items

            return items.map { item ->
                if (item.thumbnailUrl != null) return@map item
                val exactKey = item.name.lowercase()
                val dotIndex = if (item.isDirectory) -1 else item.name.lastIndexOf('.')
                val stemKey = if (dotIndex > 0) item.name.substring(0, dotIndex).lowercase() else null

                // Skip image files matching themselves
                val isThumbnailFile = !item.isDirectory && dotIndex > 0 &&
                    item.name.substring(dotIndex + 1).lowercase() in THUMBNAIL_EXTENSION_PRIORITY
                if (isThumbnailFile) return@map item

                val matched = bestThumbByKey[exactKey]?.second
                    ?: stemKey?.let { bestThumbByKey[it]?.second }
                if (matched != null) item.copy(thumbnailUrl = matched) else item
            }
        }
    }
}
