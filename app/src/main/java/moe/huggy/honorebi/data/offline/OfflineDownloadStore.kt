package moe.huggy.honorebi.data.offline

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONObject
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/** Persistent catalogue; incomplete generations are never exposed as saved videos. */
@Singleton
class OfflineDownloadStore @Inject constructor(@ApplicationContext context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("offline_downloads", Context.MODE_PRIVATE)
    private val mutableItems = MutableStateFlow(load())
    val items: StateFlow<List<OfflineDownload>> = mutableItems
    private val mutableAllowMetered = MutableStateFlow(prefs.getBoolean("allow_metered", false))
    val allowMeteredFlow: StateFlow<Boolean> = mutableAllowMetered

    var allowMetered: Boolean
        get() = prefs.getBoolean("allow_metered", false)
        set(value) { check(prefs.edit().putBoolean("allow_metered", value).commit()); mutableAllowMetered.value = value }

    @Synchronized fun put(item: OfflineDownload) {
        save(mutableItems.value.filterNot { it.id == item.id } + item)
    }

    @Synchronized fun remove(id: String) {
        save(mutableItems.value.filterNot { it.id == id })
    }

    @Synchronized fun update(id: String, change: (OfflineDownload) -> OfflineDownload): OfflineDownload? {
        val existing = mutableItems.value.firstOrNull { it.id == id } ?: return null
        val updated = change(existing)
        save(mutableItems.value.map { if (it.id == id) updated else it })
        return updated
    }

    @Synchronized fun complete(id: String, bytes: Long): List<OfflineDownload> {
        val item = mutableItems.value.first { it.id == id }
        check(item.state == OfflineDownloadState.FINALIZING)
        val old = mutableItems.value.filter { it.id != id && it.state == OfflineDownloadState.COMPLETED && it.server == item.server && it.profile == item.profile && it.videoId == item.videoId }
        save(mutableItems.value.filterNot { it in old }.map { if (it.id == id) it.copy(state = OfflineDownloadState.COMPLETED, bytes = bytes) else it })
        return old
    }

    private fun save(items: List<OfflineDownload>) {
        val array = JSONArray()
        items.forEach { item ->
            array.put(JSONObject().put("id", item.id).put("server", item.server)
                .put("profile", item.profile).put("videoId", item.videoId)
                .put("fileHash", item.fileHash).put("quality", item.quality)
                .put("title", item.title).put("generation", item.generation)
                .put("state", item.state.name).put("bytes", item.bytes)
                .put("error", item.error).put("meteredApproved", item.meteredApproved).put("programJson", item.programJson)
                .put("progressMs", item.progressMs).put("etaSeconds", item.etaSeconds))
        }
        check(prefs.edit().putString("items", array.toString()).commit())
        mutableItems.value = items
    }

    private fun load(): List<OfflineDownload> {
        val array = JSONArray(prefs.getString("items", "[]"))
        return (0 until array.length()).map { index ->
            val obj = array.getJSONObject(index)
            OfflineDownload(obj.getString("id"), obj.getString("server"), obj.getString("profile"),
                obj.getInt("videoId"), obj.getString("fileHash"), obj.getString("quality"),
                obj.getString("title"), obj.getString("generation"),
                OfflineDownloadState.valueOf(obj.getString("state")), obj.getLong("bytes"),
                obj.optString("error", ""), obj.getBoolean("meteredApproved"), obj.optString("programJson", ""),
                obj.optLong("progressMs", 0), obj.optLong("etaSeconds", -1))
        }
    }
}

enum class OfflineDownloadState { WAITING, DOWNLOADING, FINALIZING, COMPLETED, FAILED, CANCELLED, PAUSED_METERED, PAUSED }

data class OfflineDownload(
    val id: String,
    val server: String,
    val profile: String,
    val videoId: Int,
    val fileHash: String,
    val quality: String,
    val title: String,
    val generation: String,
    val state: OfflineDownloadState,
    val bytes: Long = 0,
    val error: String = "",
    val meteredApproved: Boolean = false,
    val programJson: String = "",
    val progressMs: Long = 0,
    val etaSeconds: Long = -1,
)
