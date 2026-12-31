package moe.huggy.honorebi.service

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.lifecycle.lifecycleScope
import com.beeregg2001.komorebi.MainActivity
import com.beeregg2001.komorebi.R
import com.beeregg2001.komorebi.media.BackgroundPlaybackService
import dagger.Lazy
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import moe.huggy.honorebi.data.honolink.HonoLinkClient
import moe.huggy.honorebi.data.honolink.HonoLinkRoute

/** Keeps an existing phone-to-home connection usable across brief app switches. */
internal class HonoLinkConnectionService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            getSystemService(NotificationManager::class.java).createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "HonoLink", NotificationManager.IMPORTANCE_LOW).apply {
                    setShowBadge(false)
                },
            )
        }
        val openApp = Intent(this, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_honorebi_outline)
            .setContentTitle("HonoLink")
            .setContentText(getString(R.string.honolink_status_connected))
            .setContentIntent(PendingIntent.getActivity(this, NOTIFICATION_ID, openApp, PendingIntent.FLAG_IMMUTABLE))
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setSilent(true)
            .setOngoing(true)
            .setShowWhen(false)
            .build()
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE
        } else 0
        ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, type)
        if (HonoLinkRoute.active.value == null) stopSelf(startId)
        return START_NOT_STICKY
    }

    companion object {
        private const val CHANNEL_ID = "honolink_connection"
        private const val NOTIFICATION_ID = 4106
        private const val IDLE_MS = 180_000L

        fun observe(context: Context, client: Lazy<HonoLinkClient>) {
            val process = ProcessLifecycleOwner.get()
            val visible = process.lifecycle.currentStateFlow
                .map { it.isAtLeast(Lifecycle.State.STARTED) }
                .distinctUntilChanged()
            process.lifecycleScope.launch {
                val intent = Intent(context, HonoLinkConnectionService::class.java)
                var running = false
                combine(visible, HonoLinkRoute.active) { foreground, peer ->
                    peer != null && (foreground || running)
                }.collect { needed ->
                    if (needed == running) return@collect
                    if (needed) ContextCompat.startForegroundService(context, intent)
                    else context.stopService(intent)
                    running = needed
                }
            }
            process.lifecycleScope.launch {
                HonoLinkRoute.active.first { it != null }
                combine(visible, BackgroundPlaybackService.isPlayingInBackground) { foreground, playing ->
                    !foreground && !playing
                }.distinctUntilChanged().collectLatest { idle ->
                    if (idle) delay(IDLE_MS)
                    client.get().setBackgroundIdle(idle)
                }
            }
        }
    }
}
