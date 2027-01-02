package moe.huggy.honorebi.data.offline

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.ConnectivityManager
import android.os.Build
import com.beeregg2001.komorebi.data.api.OfflineBackendTarget
import androidx.core.app.NotificationCompat
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.HttpUrl.Companion.toHttpUrl
import java.io.IOException
import java.util.concurrent.TimeUnit
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

@HiltWorker
class OfflineDownloadWorker @AssistedInject constructor(
    @Assisted private val context: Context,
    @Assisted params: WorkerParameters,
    private val store: OfflineDownloadStore,
    private val http: OkHttpClient,
) : CoroutineWorker(context, params) {
    @Volatile private var call: Call? = null

    @OptIn(kotlinx.coroutines.InternalCoroutinesApi::class)
    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val id = inputData.getString("id") ?: return@withContext Result.failure()
        val item = store.items.value.firstOrNull { it.id == id } ?: return@withContext Result.success()
        if (item.state !in OfflineDownloadManager.activeStates && item.state != OfflineDownloadState.PAUSED_METERED) return@withContext Result.success()
        locks.computeIfAbsent(id) { Mutex() }.withLock {
        val policy = OfflineNetworkPolicy(context)
        val files = OfflineGenerationStore(context)
        val directory = files.directory(item.generation)
        check(directory.isDirectory || directory.mkdirs())
        val connectivity = context.getSystemService(ConnectivityManager::class.java)
        val cancellation = coroutineContext[Job]!!.invokeOnCompletion(onCancelling = true, invokeImmediately = true) { cause ->
            if (cause != null) call?.cancel()
        }
        val callback = OfflineNetworkCallback(deniedState = { capabilities ->
            val permitted = if (capabilities == null) policy.canTransfer(store.allowMetered, item.meteredApproved)
                else policy.canTransfer(capabilities, store.allowMetered, item.meteredApproved)
            if (permitted) null else if (capabilities != null || policy.requiresApproval())
                OfflineDownloadState.PAUSED_METERED else OfflineDownloadState.WAITING
        }, cancelRequest = { call?.cancel() })
        try {
            if (item.state != OfflineDownloadState.WAITING || !files.directory(item.generation).isDirectory) {
                check(files.directory(item.generation).isDirectory || files.directory(item.generation).mkdir())
                val restarted = store.update(id) { if (it.generation == item.generation && (it.state in OfflineDownloadManager.activeStates || it.state == OfflineDownloadState.PAUSED_METERED)) it.copy(state = OfflineDownloadState.WAITING) else it }
                check(restarted?.generation == item.generation && restarted.state == OfflineDownloadState.WAITING)
            }
            if (!policy.canTransfer(store.allowMetered, item.meteredApproved)) {
                val paused = store.update(id) { if (it.generation == item.generation && it.state in OfflineDownloadManager.activeStates) it.copy(state = if (policy.requiresApproval()) OfflineDownloadState.PAUSED_METERED else OfflineDownloadState.WAITING) else it }
                if (paused?.state == OfflineDownloadState.PAUSED_METERED) {
                    OfflineDownloadNotifications.notifyStatus(context, paused)
                }
                return@withContext Result.retry()
            }
            OfflineDownloadNotifications.dismissStatus(context, id)
            setForeground(foreground(id, item.title))
            connectivity.registerDefaultNetworkCallback(callback)
            val started = store.update(id) { if (it.state == OfflineDownloadState.WAITING && it.generation == item.generation) it.copy(state = OfflineDownloadState.DOWNLOADING) else it }
            check(started?.state == OfflineDownloadState.DOWNLOADING && started.generation == item.generation)
            if (!files.directory(item.generation).resolve("thumbnail.webp").isFile) saveThumbnail(item, files, policy)
            if (!files.directory(item.generation).resolve("channel_logo.png").isFile) saveChannelLogo(item, files, policy)
            coroutineContext.ensureActive()
            val index = OfflineSegmentIndex(files.directory(item.generation))
            val url = item.server.toHttpUrl().newBuilder().addPathSegments("api/streams/video").addPathSegment(item.videoId.toString()).addPathSegment(item.quality).addPathSegment("offline-stream")
                .addQueryParameter("start_sequence", index.segments.size.toString()).addQueryParameter("file_hash", item.fileHash).build()
            val request = Request.Builder().url(url)
                .tag(OfflineBackendTarget::class.java, OfflineBackendTarget(item.server, item.profile)).build()
            call = http.newBuilder().readTimeout(0, TimeUnit.SECONDS).build().newCall(request)
            coroutineContext.ensureActive()
            if (callback.interruption != null || !policy.canTransfer(store.allowMetered, item.meteredApproved)) throw IOException("network policy changed")
            call!!.execute().use { response ->
                check(response.isSuccessful) { "HTTP ${response.code}" }
                val source = response.body!!.byteStream()
                var count = index.segments.indices.sumOf { files.directory(item.generation).resolve("segments/$it.ts").length() }
                var saved = count
                val stream = OfflineTransferInputStream(source, checkNetwork = {
                    if (isStopped || callback.interruption != null || !policy.canTransfer(store.allowMetered, item.meteredApproved)) throw IOException("download interrupted")
                }, onBytesRead = { n ->
                    count += n
                    if (count - saved >= 1024 * 1024) {
                        saved = count
                        store.update(id) { if (it.generation == item.generation && it.state == OfflineDownloadState.DOWNLOADING) it.copy(bytes = count) else it }
                    }
                })
                val totalMs = (org.json.JSONObject(item.programJson).getJSONObject("recorded_video").getDouble("duration") * 1000).toLong()
                val startedAt = android.os.SystemClock.elapsedRealtime()
                val initialMediaMs = index.segments.sumOf { it.durationMs.toLong() }
                var mediaMs = initialMediaMs
                val result = OfflineStreamReader.read(stream, files.directory(item.generation), OfflineStreamReader.Identity(item.videoId, item.fileHash, item.quality)) { duration ->
                    mediaMs += duration
                    val elapsed = android.os.SystemClock.elapsedRealtime() - startedAt
                    val eta = if (mediaMs > initialMediaMs && totalMs > mediaMs) ((totalMs - mediaMs).toDouble() * elapsed / (mediaMs - initialMediaMs) / 1000).toLong() else 0
                    store.update(id) { if (it.generation == item.generation && it.state == OfflineDownloadState.DOWNLOADING) it.copy(progressMs = mediaMs, etaSeconds = eta) else it }
                    val percent = if (totalMs > 0) (mediaMs * 100 / totalMs).toInt().coerceIn(0, 99) else 0
                    val etaMin = if (eta > 0L) (eta / 60).coerceAtLeast(1L) else null
                    val progressNotification = foreground(id, item.title, percent, etaMin)
                    context.getSystemService(NotificationManager::class.java)
                        .notify(progressNotification.notificationId, progressNotification.notification)
                }
                check(!isStopped && callback.interruption == null && policy.canTransfer(store.allowMetered, item.meteredApproved))
                val current = store.update(id) { if (it.state == OfflineDownloadState.DOWNLOADING && it.generation == item.generation) it.copy(state = OfflineDownloadState.FINALIZING) else it }
                check(current?.state == OfflineDownloadState.FINALIZING && current.generation == item.generation)
                val old = store.complete(id, result.sizeBytes)
                old.forEach { files.delete(it.generation) }
                store.items.value.firstOrNull { it.id == id }?.let { completedItem ->
                    OfflineDownloadNotifications.notifyStatus(context, completedItem)
                }
            }
            Result.success()
        } catch (e: CancellationException) {
            store.update(id) { if (it.generation == item.generation && it.state in OfflineDownloadManager.activeStates) it.copy(state = OfflineDownloadState.WAITING, bytes = 0) else it }
            throw e
        } catch (e: Exception) {
            val callbackReason = callback.interruption
            val interrupted = callbackReason != null || !policy.canTransfer(store.allowMetered, item.meteredApproved)
            val updated = store.update(id) {
                if (it.generation != item.generation || it.state !in OfflineDownloadManager.activeStates) it
                else if (isStopped) it.copy(state = OfflineDownloadState.WAITING, bytes = 0, error = "")
                else if (interrupted) it.copy(state = callbackReason ?: if (policy.requiresApproval()) OfflineDownloadState.PAUSED_METERED else OfflineDownloadState.WAITING, error = "")
                else it.copy(state = OfflineDownloadState.FAILED, error = e.message.orEmpty())
            }
            if (updated?.generation == item.generation && updated.state in setOf(OfflineDownloadState.PAUSED_METERED, OfflineDownloadState.FAILED)) {
                OfflineDownloadNotifications.notifyStatus(context, updated)
            }
            if (interrupted && updated?.generation == item.generation && updated.state in setOf(OfflineDownloadState.WAITING, OfflineDownloadState.PAUSED_METERED)) Result.retry() else Result.failure()
        } finally {
            runCatching { connectivity.unregisterNetworkCallback(callback) }
            call = null
            cancellation.dispose()
        }
        }
    }

    private companion object { val locks = ConcurrentHashMap<String, Mutex>() }

    private fun saveThumbnail(item: OfflineDownload, files: OfflineGenerationStore, policy: OfflineNetworkPolicy) {
        if (!policy.canTransfer(store.allowMetered, item.meteredApproved)) return
        val thumbnail = files.directory(item.generation).resolve("thumbnail.webp")
        var saved = false
        try {
            val url = item.server.toHttpUrl().newBuilder().addPathSegments("api/videos")
                .addPathSegment(item.videoId.toString()).addPathSegment("thumbnail").build()
            val request = Request.Builder().url(url)
                .tag(OfflineBackendTarget::class.java, OfflineBackendTarget(item.server, item.profile)).build()
            call = http.newBuilder().callTimeout(10, TimeUnit.SECONDS).build().newCall(request)
            if (!policy.canTransfer(store.allowMetered, item.meteredApproved)) return
            call!!.execute().use { response ->
                if (response.isSuccessful) {
                    val source = OfflineTransferInputStream(response.body.byteStream(), checkNetwork = {
                        if (isStopped || !policy.canTransfer(store.allowMetered, item.meteredApproved)) throw IOException("download interrupted")
                    }, onBytesRead = {})
                    thumbnail.outputStream().use { source.copyTo(it) }
                    saved = true
                }
            }
        } catch (_: IOException) {
            // Artwork is optional; the completed media remains usable without it.
        } finally {
            if (!saved) thumbnail.delete()
        }
    }

    private fun saveChannelLogo(item: OfflineDownload, files: OfflineGenerationStore, policy: OfflineNetworkPolicy) {
        if (!policy.canTransfer(store.allowMetered, item.meteredApproved)) return
        val displayChannelId = runCatching {
            val channel = org.json.JSONObject(item.programJson).optJSONObject("channel")
            channel?.optString("display_channel_id").orEmpty().ifBlank { channel?.optString("id").orEmpty() }
        }.getOrDefault("")
        if (displayChannelId.isBlank()) return
        val logo = files.directory(item.generation).resolve("channel_logo.png")
        var saved = false
        try {
            val url = item.server.toHttpUrl().newBuilder().addPathSegments("api/channels")
                .addPathSegment(displayChannelId).addPathSegment("logo").build()
            val request = Request.Builder().url(url)
                .tag(OfflineBackendTarget::class.java, OfflineBackendTarget(item.server, item.profile)).build()
            call = http.newBuilder().callTimeout(10, TimeUnit.SECONDS).build().newCall(request)
            if (!policy.canTransfer(store.allowMetered, item.meteredApproved)) return
            call!!.execute().use { response ->
                if (response.isSuccessful) {
                    val source = OfflineTransferInputStream(response.body.byteStream(), checkNetwork = {
                        if (isStopped || !policy.canTransfer(store.allowMetered, item.meteredApproved)) throw IOException("download interrupted")
                    }, onBytesRead = {})
                    logo.outputStream().use { source.copyTo(it) }
                    saved = true
                }
            }
        } catch (_: IOException) {
            // Channel logo is optional; the completed media remains usable without it.
        } finally {
            if (!saved) logo.delete()
        }
    }

    private fun foreground(downloadId: String, title: String, progress: Int? = null, etaMinutes: Long? = null): ForegroundInfo {
        val notification = OfflineDownloadNotifications.buildProgressNotification(
            context = context,
            downloadId = downloadId,
            title = title,
            percent = progress,
            etaMinutes = etaMinutes,
        )
        val notificationId = OfflineDownloadNotifications.progressNotificationId(downloadId)
        return if (Build.VERSION.SDK_INT >= 29) ForegroundInfo(notificationId, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC) else ForegroundInfo(notificationId, notification)
    }
}
