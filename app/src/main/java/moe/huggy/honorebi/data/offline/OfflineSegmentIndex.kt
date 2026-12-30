package moe.huggy.honorebi.data.offline

import android.util.AtomicFile
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** Indexes only complete segments; a partial segment is never a resume point. */
internal class OfflineSegmentIndex(directory: File) {
    data class Segment(val durationMs: Int, val discontinuity: Boolean)
    private val file = AtomicFile(directory.resolve("segments.json"))
    val segments: MutableList<Segment> = if (file.baseFile.exists()) {
        val array = JSONArray(file.readFully().toString(Charsets.UTF_8))
        (0 until array.length()).map { i ->
            val item = array.getJSONObject(i)
            Segment(item.getInt("durationMs"), item.getBoolean("discontinuity"))
        }.toMutableList()
    } else mutableListOf()

    fun append(durationMs: Int, discontinuity: Boolean) {
        val updated = segments + Segment(durationMs, discontinuity)
        val data = JSONArray()
        updated.forEach { data.put(JSONObject().put("durationMs", it.durationMs).put("discontinuity", it.discontinuity)) }
        val output = file.startWrite()
        try {
            output.write(data.toString().toByteArray(Charsets.UTF_8))
            file.finishWrite(output)
        } catch (error: Exception) {
            file.failWrite(output)
            throw error
        }
        segments.add(updated.last())
    }
}
