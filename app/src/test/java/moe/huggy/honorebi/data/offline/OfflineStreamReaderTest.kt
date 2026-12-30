package moe.huggy.honorebi.data.offline

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.EOFException

@RunWith(RobolectricTestRunner::class)
class OfflineStreamReaderTest {
    @get:Rule val temporaryFolder = TemporaryFolder()
    private val identity = OfflineStreamReader.Identity(42, "hash", "720p")

    private fun stream(sequence: Int = 0, terminal: Boolean = true, totalSegments: Int = 1): ByteArray {
        val bytes = ByteArrayOutputStream()
        DataOutputStream(bytes).use { output ->
            output.writeBytes("KTVODLP\n")
            val metadata = """{"video_id":42,"file_hash":"hash","quality":"720p"}""".toByteArray()
            output.writeInt(metadata.size)
            output.write(metadata)
            output.writeInt(sequence)
            output.writeInt(1500)
            output.writeInt(3)
            output.write(byteArrayOf(1, 2, 3))
            if (terminal) {
                output.writeInt(-1)
                output.writeInt(totalSegments)
            }
        }
        return bytes.toByteArray()
    }

    @Test fun writesPlayablePlaylistAndSegment() {
        val directory = temporaryFolder.newFolder()
        val result = OfflineStreamReader.read(ByteArrayInputStream(stream()), directory, identity)
        assertEquals(1, result.segmentCount)
        assertEquals(3L, result.sizeBytes)
        assertEquals(listOf<Byte>(1, 2, 3), directory.resolve("segments/0.ts").readBytes().toList())
        assertEquals("#EXTM3U\n#EXT-X-VERSION:6\n#EXT-X-PLAYLIST-TYPE:VOD\n#EXT-X-TARGETDURATION:2\n#EXTINF:1.500,\nsegments/0.ts\n#EXT-X-ENDLIST\n", result.playlist.readText())
    }

    @Test fun rejectsWrongIdentityAndSequence() {
        assertThrows(IllegalArgumentException::class.java) {
            OfflineStreamReader.read(ByteArrayInputStream(stream()), temporaryFolder.newFolder(), identity.copy(fileHash = "other"))
        }
        assertThrows(IllegalArgumentException::class.java) {
            OfflineStreamReader.read(ByteArrayInputStream(stream(sequence = 1)), temporaryFolder.newFolder(), identity)
        }
    }

    @Test fun rejectsMissingTerminal() {
        assertThrows(EOFException::class.java) {
            OfflineStreamReader.read(ByteArrayInputStream(stream(terminal = false)), temporaryFolder.newFolder(), identity)
        }
    }

    @Test fun resumesAfterLastCompleteSegment() {
        val directory = temporaryFolder.newFolder()
        assertThrows(EOFException::class.java) {
            OfflineStreamReader.read(ByteArrayInputStream(stream(terminal = false)), directory, identity)
        }
        assertEquals(1, OfflineSegmentIndex(directory).segments.size)
        val result = OfflineStreamReader.read(ByteArrayInputStream(stream(sequence = 1, totalSegments = 2)), directory, identity)
        assertEquals(2, result.segmentCount)
        assertEquals(6L, result.sizeBytes)
        assertEquals(listOf<Byte>(1, 2, 3), directory.resolve("segments/0.ts").readBytes().toList())
        assertEquals(listOf<Byte>(1, 2, 3), directory.resolve("segments/1.ts").readBytes().toList())
        assertEquals("#EXTM3U\n#EXT-X-VERSION:6\n#EXT-X-PLAYLIST-TYPE:VOD\n#EXT-X-TARGETDURATION:2\n#EXTINF:1.500,\nsegments/0.ts\n#EXT-X-DISCONTINUITY\n#EXTINF:1.500,\nsegments/1.ts\n#EXT-X-ENDLIST\n", result.playlist.readText())
    }
}
