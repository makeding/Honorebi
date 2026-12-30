package moe.huggy.honorebi.data.offline

import android.content.Context
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

@Singleton
class OfflineDownloadManager @Inject constructor(
    @ApplicationContext private val context: Context,
    val store: OfflineDownloadStore,
) {
    private val files = OfflineGenerationStore(context)
    private val work = WorkManager.getInstance(context)

    init {
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            synchronized(this@OfflineDownloadManager) {
                files.removeUnreferenced(store.items.value.mapTo(mutableSetOf()) { it.generation })
            }
        }
    }

    @Synchronized fun enqueue(server: String, profile: String, videoId: Int, fileHash: String, quality: String, title: String, programJson: String, meteredApproved: Boolean = false): String {
        val normalizedServer = server.trimEnd('/')
        check(canEnqueue(store.items.value, normalizedServer, profile, videoId))
        // Clean up any stale failed/cancelled entries for the same video so the list never accumulates dead cards.
        store.items.value
            .filter {
                it.server == normalizedServer &&
                    it.profile == profile &&
                    it.videoId == videoId &&
                    it.state in setOf(OfflineDownloadState.FAILED, OfflineDownloadState.CANCELLED)
            }
            .forEach { stale ->
                store.remove(stale.id)
                files.delete(stale.generation)
            }
        val (generation, _) = files.create()
        val item = OfflineDownload(UUID.randomUUID().toString(), normalizedServer, profile, videoId, fileHash, quality, title, generation, OfflineDownloadState.WAITING, meteredApproved = meteredApproved, programJson = programJson)
        store.put(item)
        schedule(item.id)
        return item.id
    }

    @Synchronized fun resume(id: String, meteredApproved: Boolean = false) {
        val item = store.items.value.first { it.id == id }
        check(item.state in setOf(OfflineDownloadState.FAILED, OfflineDownloadState.CANCELLED, OfflineDownloadState.PAUSED_METERED, OfflineDownloadState.PAUSED))
        OfflineDownloadNotifications.dismissStatus(context, id)
        store.put(item.copy(state = OfflineDownloadState.WAITING, error = "", meteredApproved = meteredApproved, etaSeconds = -1))
        schedule(id)
    }

    @Synchronized fun pause(id: String) {
        val updated = store.update(id) { if (it.state in activeStates) it.copy(state = OfflineDownloadState.PAUSED, etaSeconds = -1) else it }
        work.cancelUniqueWork(workName(id))
        if (updated?.state == OfflineDownloadState.PAUSED) {
            OfflineDownloadNotifications.notifyStatus(context, updated)
        }
    }

    @Synchronized fun cancel(id: String) {
        val existing = store.items.value.firstOrNull { it.id == id }
        work.cancelUniqueWork(workName(id))
        OfflineDownloadNotifications.dismissAll(context, id)
        store.remove(id)
        if (existing != null) files.delete(existing.generation)
    }

    @Synchronized fun delete(id: String) {
        val item = store.items.value.first { it.id == id }
        check(item.state !in pendingStates)
        OfflineDownloadNotifications.dismissAll(context, id)
        store.remove(id)
        files.delete(item.generation)
    }

    @Synchronized fun setAllowMetered(allow: Boolean) {
        store.allowMetered = allow
        if (!allow) return
        store.items.value.filter { it.state == OfflineDownloadState.PAUSED_METERED }.forEach { item ->
            val updated = store.update(item.id) {
                if (it.generation == item.generation && it.state == OfflineDownloadState.PAUSED_METERED)
                    it.copy(state = OfflineDownloadState.WAITING, error = "")
                else it
            }
            if (updated?.generation == item.generation && updated.state == OfflineDownloadState.WAITING) {
                work.cancelUniqueWork(workName(item.id))
                schedule(item.id)
            }
        }
    }

    private fun schedule(id: String) {
        val request = OneTimeWorkRequestBuilder<OfflineDownloadWorker>()
            .setInputData(workDataOf("id" to id))
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .build()
        work.enqueueUniqueWork(workName(id), ExistingWorkPolicy.REPLACE, request)
    }

    private fun workName(id: String) = "offline-download-$id"
    companion object {
        val activeStates = setOf(OfflineDownloadState.WAITING, OfflineDownloadState.DOWNLOADING, OfflineDownloadState.FINALIZING)
        val pendingStates = activeStates + setOf(OfflineDownloadState.PAUSED_METERED, OfflineDownloadState.PAUSED)
        fun canEnqueue(items: List<OfflineDownload>, server: String, profile: String, videoId: Int): Boolean =
            items.none { it.server == server.trimEnd('/') && it.profile == profile && it.videoId == videoId && it.state in pendingStates }
    }
}
