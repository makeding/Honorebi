package com.beeregg2001.komorebi.ui.video.smb

import android.net.Uri
import android.webkit.MimeTypeMap
import coil.ImageLoader
import coil.decode.DataSource
import coil.decode.ImageSource
import coil.fetch.FetchResult
import coil.fetch.Fetcher
import coil.fetch.SourceResult
import coil.request.Options
import com.beeregg2001.komorebi.data.SettingsRepository
import com.beeregg2001.komorebi.ui.video.smb.player.SmbContextBuilder
import com.beeregg2001.komorebi.viewmodel.SmbServer
import jcifs.smb.SmbFile
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import okio.Buffer
import okio.FileSystem
import okio.buffer
import okio.source
import java.io.ByteArrayOutputStream
import java.io.IOException

/**
 * Coil [Fetcher] that loads sibling thumbnail images referenced by `smb://` URLs.
 * Reads credentials from [SettingsRepository] and reuses Coil's disk cache when enabled.
 */
class SmbImageFetcher(
    private val smbUrl: String,
    private val options: Options,
    private val imageLoader: ImageLoader,
    private val settingsRepository: SettingsRepository,
) : Fetcher {

    override suspend fun fetch(): FetchResult = withContext(Dispatchers.IO) {
        val diskCache = imageLoader.diskCache
        val cacheKey = options.diskCacheKey ?: smbUrl

        if (options.diskCachePolicy.readEnabled && diskCache != null) {
            val snapshot = diskCache.openSnapshot(cacheKey)
            if (snapshot != null) {
                return@withContext SourceResult(
                    source = ImageSource(
                        file = snapshot.data,
                        fileSystem = FileSystem.SYSTEM,
                        diskCacheKey = cacheKey,
                        closeable = snapshot,
                    ),
                    mimeType = inferMimeType(smbUrl),
                    dataSource = DataSource.DISK,
                )
            }
        }

        val servers = settingsRepository.allSmbServers.first()
        val server = findMatchingSmbServer(smbUrl, servers)
        val cifsContext = SmbContextBuilder.build(server?.user.orEmpty(), server?.password.orEmpty())
        val bytes = try {
            SmbFile(smbUrl, cifsContext).use { smbFile ->
                if (!smbFile.exists() || smbFile.isDirectory) {
                    throw IOException("SMB thumbnail not found: $smbUrl")
                }
                val fileLength = runCatching { smbFile.length() }.getOrDefault(0L)
                if (fileLength > MAX_THUMBNAIL_BYTES) {
                    throw IOException("SMB thumbnail exceeds max size ($fileLength bytes): $smbUrl")
                }
                smbFile.inputStream.use { input ->
                    val out = ByteArrayOutputStream(
                        fileLength.coerceIn(4096L, 256L * 1024L).toInt(),
                    )
                    val chunk = ByteArray(16 * 1024)
                    var total = 0L
                    while (true) {
                        val read = input.read(chunk)
                        if (read < 0) break
                        total += read
                        if (total > MAX_THUMBNAIL_BYTES) {
                            throw IOException("SMB thumbnail stream exceeded max size: $smbUrl")
                        }
                        out.write(chunk, 0, read)
                    }
                    out.toByteArray()
                }
            }
        } catch (e: CancellationException) {
            throw e
        } finally {
            runCatching { cifsContext.close() }
        }

        if (bytes.isEmpty()) {
            throw IOException("SMB thumbnail is empty: $smbUrl")
        }

        if (options.diskCachePolicy.writeEnabled && diskCache != null) {
            val editor = diskCache.openEditor(cacheKey)
            if (editor != null) {
                try {
                    FileSystem.SYSTEM.write(editor.data) {
                        write(bytes)
                    }
                    val snapshot = editor.commitAndOpenSnapshot()
                    if (snapshot != null) {
                        return@withContext SourceResult(
                            source = ImageSource(
                                file = snapshot.data,
                                fileSystem = FileSystem.SYSTEM,
                                diskCacheKey = cacheKey,
                                closeable = snapshot,
                            ),
                            mimeType = inferMimeType(smbUrl),
                            dataSource = DataSource.NETWORK,
                        )
                    }
                } catch (e: CancellationException) {
                    runCatching { editor.abort() }
                    throw e
                } catch (_: Exception) {
                    runCatching { editor.abort() }
                }
            }
        }

        val buffer = Buffer().write(bytes)
        SourceResult(
            source = ImageSource(source = buffer, context = options.context),
            mimeType = inferMimeType(smbUrl),
            dataSource = DataSource.NETWORK,
        )
    }

    class Factory(
        private val settingsRepository: SettingsRepository,
    ) : Fetcher.Factory<Any> {
        override fun create(data: Any, options: Options, imageLoader: ImageLoader): Fetcher? {
            val url = when (data) {
                is String -> data
                is Uri -> data.toString()
                else -> return null
            }
            if (!url.startsWith("smb://", ignoreCase = true)) return null
            return SmbImageFetcher(
                smbUrl = url,
                options = options,
                imageLoader = imageLoader,
                settingsRepository = settingsRepository,
            )
        }
    }

    companion object {
        private const val MAX_THUMBNAIL_BYTES = 16L * 1024L * 1024L

        internal fun findMatchingSmbServer(path: String, servers: List<SmbServer>): SmbServer? =
            servers.find { server ->
                val host = server.ip.substringBefore('/')
                val port = server.port.ifEmpty { "445" }
                path.startsWith("smb://$host:$port/", ignoreCase = true) ||
                    path.startsWith("smb://$host/", ignoreCase = true)
            }

        private fun inferMimeType(url: String): String? {
            val ext = url.substringAfterLast('.', "").lowercase()
            return when (ext) {
                "jpg", "jpeg" -> "image/jpeg"
                "png" -> "image/png"
                "webp" -> "image/webp"
                else -> MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext)
            }
        }
    }
}
