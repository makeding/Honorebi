package moe.huggy.honorebi.data.offline

import org.json.JSONObject
import java.io.DataInputStream
import java.io.File
import java.io.InputStream
import java.util.Locale
import kotlin.math.ceil

/** Decodes one HonomiTV offline stream into an unpublished generation directory. */
object OfflineStreamReader {
    data class Identity(val videoId: Int, val fileHash: String, val quality: String)
    data class Result(val segmentCount: Int, val sizeBytes: Long, val playlist: File)

    fun read(input: InputStream, directory: File, expected: Identity, onSegment: (Long) -> Unit = {}): Result {
        check(directory.isDirectory && directory.listFiles()?.all { it.name == "thumbnail.webp" } == true)
        val stream = DataInputStream(input)
        val magic = ByteArray(8)
        stream.readFully(magic)
        require(magic.contentEquals("KTVODLP\n".toByteArray(Charsets.US_ASCII)))
        val metadataLength = stream.readInt()
        require(metadataLength in 1..1_048_576)
        val metadataBytes = ByteArray(metadataLength)
        stream.readFully(metadataBytes)
        val metadata = JSONObject(String(metadataBytes, Charsets.UTF_8))
        require(metadata.getInt("video_id") == expected.videoId)
        require(metadata.getString("file_hash") == expected.fileHash)
        require(metadata.getString("quality") == expected.quality)

        val segments = File(directory, "segments")
        check(segments.mkdir())
        val durations = mutableListOf<Int>()
        var total = 0L
        val buffer = ByteArray(64 * 1024)
        while (true) {
            val sequence = stream.readInt()
            if (sequence == -1) {
                require(stream.readInt() == durations.size && durations.isNotEmpty())
                break
            }
            val duration = stream.readInt()
            val length = stream.readInt()
            require(sequence == durations.size && duration > 0 && length in 1..134_217_728)
            File(segments, "$sequence.ts").outputStream().buffered().use { output ->
                var remaining = length
                while (remaining > 0) {
                    val count = minOf(remaining, buffer.size)
                    stream.readFully(buffer, 0, count)
                    output.write(buffer, 0, count)
                    remaining -= count
                }
            }
            durations.add(duration)
            onSegment(duration.toLong())
            total += length
        }
        val playlist = File(directory, "playlist.m3u8")
        playlist.bufferedWriter().use { writer ->
            writer.write("#EXTM3U\n#EXT-X-VERSION:6\n#EXT-X-PLAYLIST-TYPE:VOD\n")
            writer.write("#EXT-X-TARGETDURATION:${ceil(durations.max() / 1000.0).toInt()}\n")
            durations.forEachIndexed { index, duration ->
                writer.write(String.format(Locale.US, "#EXTINF:%.3f,\nsegments/%d.ts\n", duration / 1000.0, index))
            }
            writer.write("#EXT-X-ENDLIST\n")
        }
        return Result(durations.size, total, playlist)
    }
}
