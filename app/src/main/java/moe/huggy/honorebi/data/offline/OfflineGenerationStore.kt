package moe.huggy.honorebi.data.offline

import android.content.Context
import java.io.File
import java.util.UUID

/** Owns private generation directories; publication is the metadata owner's responsibility. */
class OfflineGenerationStore(context: Context) {
    private val root = File(context.filesDir, "offline-generations")

    fun create(): Pair<String, File> {
        check(root.isDirectory || root.mkdirs())
        val id = UUID.randomUUID().toString()
        val directory = File(root, id)
        check(directory.mkdir())
        return id to directory
    }

    fun directory(id: String): File {
        require(UUID.fromString(id).toString() == id)
        return File(root, id)
    }

    fun delete(id: String) {
        val directory = directory(id)
        check(!directory.exists() || directory.deleteRecursively() || !directory.exists())
    }
}
