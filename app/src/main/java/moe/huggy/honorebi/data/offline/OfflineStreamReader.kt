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
        check(directory.isDirectory)
        val index = OfflineSegmentIndex(directory)
        val startSequence = index.segments.size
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
        check(segments.isDirectory || segments.mkdir())
        var total = index.segments.indices.sumOf { sequence ->
            val file = File(segments, "$sequence.ts")
            check(file.isFile)
            file.length()
        }
        val buffer = ByteArray(64 * 1024)
        while (true) {
            val sequence = stream.readInt()
            if (sequence == -1) {
                require(stream.readInt() == index.segments.size && index.segments.isNotEmpty())
                break
            }
            val duration = stream.readInt()
            val length = stream.readInt()
            require(sequence == index.segments.size && duration > 0 && length in 1..134_217_728)
            val partial = File(segments, "$sequence.part")
            partial.outputStream().buffered().use { output ->
                var remaining = length
                while (remaining > 0) {
                    val count = minOf(remaining, buffer.size)
                    stream.readFully(buffer, 0, count)
                    output.write(buffer, 0, count)
                    remaining -= count
                }
            }
            check(partial.renameTo(File(segments, "$sequence.ts")))
            index.append(duration, startSequence > 0 && sequence == startSequence)
            onSegment(duration.toLong())
            total += length
        }
        val playlist = File(directory, "playlist.m3u8")
        playlist.bufferedWriter().use { writer ->
            writer.write("#EXTM3U\n#EXT-X-VERSION:6\n#EXT-X-PLAYLIST-TYPE:VOD\n")
            writer.write("#EXT-X-TARGETDURATION:${ceil(index.segments.maxOf { it.durationMs } / 1000.0).toInt()}\n")
            index.segments.forEachIndexed { sequence, segment ->
                if (segment.discontinuity) writer.write("#EXT-X-DISCONTINUITY\n")
                writer.write(String.format(Locale.US, "#EXTINF:%.3f,\nsegments/%d.ts\n", segment.durationMs / 1000.0, sequence))
            }
            writer.write("#EXT-X-ENDLIST\n")
        }
        return Result(index.segments.size, total, playlist)
    }
}
