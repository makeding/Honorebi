package moe.huggy.honorebi.data.offline

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import com.beeregg2001.komorebi.MainActivity
import com.beeregg2001.komorebi.R
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

internal object OfflineDownloadNotifications {
    const val CHANNEL_PROGRESS = "offline_download"
    const val CHANNEL_STATUS = "offline_download_status"

    const val ACTION_PAUSE = "moe.huggy.honorebi.offline.ACTION_PAUSE"
    const val ACTION_RESUME = "moe.huggy.honorebi.offline.ACTION_RESUME"
    const val ACTION_RESUME_METERED = "moe.huggy.honorebi.offline.ACTION_RESUME_METERED"
    const val ACTION_CANCEL = "moe.huggy.honorebi.offline.ACTION_CANCEL"
    const val EXTRA_DOWNLOAD_ID = "download_id"

    fun progressNotificationId(downloadId: String): Int = downloadId.hashCode()
    fun statusNotificationId(downloadId: String): Int = ("status:$downloadId").hashCode()

    private fun ensureChannels(context: Context) {
        if (Build.VERSION.SDK_INT < 26) return
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_PROGRESS, "Offline downloads", NotificationManager.IMPORTANCE_LOW)
        )
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_STATUS, "Offline download alerts", NotificationManager.IMPORTANCE_DEFAULT)
        )
    }

    private fun openListIntent(context: Context, requestCode: Int): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            action = MainActivity.ACTION_OPEN_OFFLINE_DOWNLOADS
            addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        return PendingIntent.getActivity(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun actionIntent(context: Context, action: String, downloadId: String, salt: Int): PendingIntent {
        val intent = Intent(context, OfflineDownloadActionReceiver::class.java).apply {
            this.action = action
            putExtra(EXTRA_DOWNLOAD_ID, downloadId)
        }
        return PendingIntent.getBroadcast(
            context,
            (downloadId.hashCode() * 31) + salt,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    fun buildProgressNotification(
        context: Context,
        downloadId: String,
        title: String,
        percent: Int? = null,
        etaMinutes: Long? = null,
    ): Notification {
        ensureChannels(context)
        val text = when {
            percent != null && etaMinutes != null && etaMinutes > 0L ->
                context.getString(R.string.mobile_offline_progress, percent, etaMinutes)
            percent != null -> "$percent%"
            else -> context.getString(R.string.mobile_offline_downloading)
        }
        return NotificationCompat.Builder(context, CHANNEL_PROGRESS)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle(title)
            .setContentText(text)
            .setContentIntent(openListIntent(context, 4301))
            .setProgress(100, percent ?: 0, percent == null)
            .setOnlyAlertOnce(true)
            .setOngoing(true)
            .addAction(
                android.R.drawable.ic_media_pause,
                context.getString(R.string.mobile_offline_pause),
                actionIntent(context, ACTION_PAUSE, downloadId, 1),
            )
            .addAction(
                android.R.drawable.ic_menu_close_clear_cancel,
                context.getString(android.R.string.cancel),
                actionIntent(context, ACTION_CANCEL, downloadId, 2),
            )
            .build()
    }

    fun notifyStatus(context: Context, item: OfflineDownload) {
        ensureChannels(context)
        val manager = context.getSystemService(NotificationManager::class.java)
        val builder = NotificationCompat.Builder(context, CHANNEL_STATUS)
            .setContentTitle(item.title)
            .setContentIntent(openListIntent(context, 4302))
            .setOnlyAlertOnce(true)

        when (item.state) {
            OfflineDownloadState.PAUSED_METERED -> {
                builder
                    .setSmallIcon(android.R.drawable.stat_sys_warning)
                    .setContentText(context.getString(R.string.mobile_offline_paused))
                    .addAction(
                        android.R.drawable.ic_media_play,
                        context.getString(R.string.mobile_offline_continue),
                        actionIntent(context, ACTION_RESUME_METERED, item.id, 3),
                    )
                    .addAction(
                        android.R.drawable.ic_menu_close_clear_cancel,
                        context.getString(android.R.string.cancel),
                        actionIntent(context, ACTION_CANCEL, item.id, 4),
                    )
            }
            OfflineDownloadState.PAUSED -> {
                builder
                    .setSmallIcon(android.R.drawable.ic_media_pause)
                    .setContentText(context.getString(R.string.mobile_offline_paused_manual))
                    .addAction(
                        android.R.drawable.ic_media_play,
                        context.getString(R.string.mobile_offline_continue),
                        actionIntent(context, ACTION_RESUME, item.id, 5),
                    )
                    .addAction(
                        android.R.drawable.ic_menu_close_clear_cancel,
                        context.getString(android.R.string.cancel),
                        actionIntent(context, ACTION_CANCEL, item.id, 6),
                    )
            }
            OfflineDownloadState.FAILED -> {
                builder
                    .setSmallIcon(android.R.drawable.stat_notify_error)
                    .setContentText(item.error.ifBlank { context.getString(R.string.mobile_offline_failed) })
                    .addAction(
                        android.R.drawable.ic_menu_rotate,
                        context.getString(R.string.onair_retry),
                        actionIntent(context, ACTION_RESUME, item.id, 7),
                    )
                    .addAction(
                        android.R.drawable.ic_menu_close_clear_cancel,
                        context.getString(android.R.string.cancel),
                        actionIntent(context, ACTION_CANCEL, item.id, 8),
                    )
            }
            OfflineDownloadState.COMPLETED -> {
                builder
                    .setSmallIcon(android.R.drawable.stat_sys_download_done)
                    .setContentText(context.getString(R.string.mobile_offline_completed))
                    .setAutoCancel(true)
            }
            else -> return
        }
        runCatching { manager.notify(statusNotificationId(item.id), builder.build()) }
    }

    fun dismissStatus(context: Context, downloadId: String) {
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.cancel(statusNotificationId(downloadId))
    }

    fun dismissAll(context: Context, downloadId: String) {
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.cancel(progressNotificationId(downloadId))
        manager.cancel(statusNotificationId(downloadId))
    }
}

@AndroidEntryPoint
class OfflineDownloadActionReceiver : BroadcastReceiver() {
    @Inject lateinit var manager: OfflineDownloadManager

    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getStringExtra(OfflineDownloadNotifications.EXTRA_DOWNLOAD_ID) ?: return
        val item = manager.store.items.value.firstOrNull { it.id == id }
        when (intent.action) {
            OfflineDownloadNotifications.ACTION_PAUSE -> {
                if (item != null && item.state in OfflineDownloadManager.activeStates) {
                    manager.pause(id)
                }
            }
            OfflineDownloadNotifications.ACTION_RESUME -> {
                if (item != null && item.state in setOf(
                        OfflineDownloadState.FAILED,
                        OfflineDownloadState.CANCELLED,
                        OfflineDownloadState.PAUSED_METERED,
                        OfflineDownloadState.PAUSED,
                    )
                ) {
                    manager.resume(id, meteredApproved = item.meteredApproved)
                }
            }
            OfflineDownloadNotifications.ACTION_RESUME_METERED -> {
                if (item != null && item.state in setOf(
                        OfflineDownloadState.FAILED,
                        OfflineDownloadState.CANCELLED,
                        OfflineDownloadState.PAUSED_METERED,
                        OfflineDownloadState.PAUSED,
                    )
                ) {
                    manager.resume(id, meteredApproved = true)
                }
            }
            OfflineDownloadNotifications.ACTION_CANCEL -> {
                manager.cancel(id)
            }
        }
    }
}
