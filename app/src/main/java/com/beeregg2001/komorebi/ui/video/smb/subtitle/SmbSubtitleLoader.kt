package com.beeregg2001.komorebi.ui.video.smb.subtitle

import com.beeregg2001.komorebi.ui.video.smb.SmbDirectoryReader
import com.beeregg2001.komorebi.ui.video.smb.player.SmbContextBuilder
import com.beeregg2001.komorebi.viewmodel.SmbServer
import jcifs.smb.SmbFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.FileNotFoundException

object SmbSubtitleLoader {
    private const val MAX_SUBTITLE_BYTES = 16 * 1024 * 1024

    suspend fun loadTrack(
        path: String,
        fileName: String,
        servers: List<SmbServer>,
    ): SmbSubtitleTrack = withContext(Dispatchers.IO) {
        val server = servers.find {
            val host = it.ip.substringBefore('/')
            val port = it.port.ifEmpty { "445" }
            path.startsWith("smb://$host:$port/") || path.startsWith("smb://$host/")
        }
        val context = SmbContextBuilder.build(server?.user.orEmpty(), server?.password.orEmpty())
        try {
            SmbFile(path, context).use { file ->
                if (!file.exists()) throw FileNotFoundException(path)
                val bytes = file.inputStream.use { input ->
                    val buffer = input.readNBytes(MAX_SUBTITLE_BYTES + 1)
                    if (buffer.size > MAX_SUBTITLE_BYTES) {
                        throw IllegalArgumentException("字幕ファイルサイズが大きすぎます。")
                    }
                    buffer
                }
                val cues = SmbSubtitleParser.parse(fileName, bytes)
                val sourceType = if (fileName.endsWith(".srt", ignoreCase = true)) {
                    SmbSubtitleSourceType.EXTERNAL_SRT
                } else {
                    SmbSubtitleSourceType.EXTERNAL_ASS
                }
                SmbSubtitleTrack(
                    id = "ext:$path",
                    label = fileName,
                    sourceType = sourceType,
                    path = path,
                    cues = cues,
                )
            }
        } finally {
            context.close()
        }
    }

    suspend fun discoverCompanionTracks(
        videoPath: String,
        videoName: String,
        servers: List<SmbServer>,
        directoryReader: SmbDirectoryReader,
    ): List<SmbSubtitleTrack> = runCatching {
        val parentDir = videoPath.substringBeforeLast('/') + "/"
        val baseName = videoName.substringBeforeLast('.')
        val entries = directoryReader.read(parentDir, servers)
        val candidates = entries
            .filter { !it.isDirectory && SmbSubtitleParser.isSupportedSubtitleFile(it.name) }
            .sortedWith(
                compareByDescending<com.beeregg2001.komorebi.ui.video.smb.SmbItem> {
                    it.name.startsWith(baseName, ignoreCase = true)
                }.thenBy { it.name.lowercase() }
            )
            .take(8)
        candidates.mapNotNull { item ->
            runCatching { loadTrack(item.path, item.name, servers) }.getOrNull()
        }
    }.getOrDefault(emptyList())
}
