package moe.huggy.honolink.ipc

import android.os.ParcelFileDescriptor
import android.system.Os
import android.system.OsConstants
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.Closeable
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.util.concurrent.atomic.AtomicBoolean

/** Shared IPC framing. One reader; writers serialize complete messages. */
internal class FrameSocket(private val fd: ParcelFileDescriptor) : Closeable {
    private val input = DataInputStream(BufferedInputStream(FileInputStream(fd.fileDescriptor)))
    private val output = DataOutputStream(BufferedOutputStream(FileOutputStream(fd.fileDescriptor)))
    private val closed = AtomicBoolean()
    class Frame(val type: Int, val data: ByteArray)

    fun read(): Frame {
        val type = input.readUnsignedByte()
        val size = input.readInt()
        if (type !in OPEN..SDP || size !in 0..MAX_FRAME || (type == OPEN && size != 0)) throw IOException("Invalid frame")
        return Frame(type, ByteArray(size).also { input.readFully(it) })
    }

    @Synchronized fun write(type: Int, data: ByteArray) {
        if (closed.get() || data.size > MAX_FRAME) throw IOException("Channel closed")
        output.writeByte(type)
        output.writeInt(data.size)
        output.write(data)
        output.flush()
    }

    override fun close() {
        if (!closed.compareAndSet(false, true)) return
        try {
            Os.shutdown(fd.fileDescriptor, OsConstants.SHUT_RDWR)
        } finally {
            fd.close()
        }
    }

    companion object {
        const val OPEN = 0
        const val TEXT = 1
        const val BINARY = 2
        const val SDP = 3
        const val UDP_ONLY = 1
        const val QUICK_CHECK = 2
        private const val MAX_FRAME = 1024 * 1024
    }
}
