package com.beeregg2001.komorebi

import moe.huggy.honorebi.device.enableTelevisionComponents
import moe.huggy.honorebi.device.isTelevisionDevice
import moe.huggy.honorebi.data.honolink.HonoLinkClient
import moe.huggy.honorebi.data.honolink.HonoLinkPlugin
import moe.huggy.honorebi.data.honolink.HonoLinkRoute
import moe.huggy.honorebi.data.honolink.JellyfinHonoLink

import android.app.ActivityManager
import android.app.Application
import android.os.Build
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.disk.DiskCache
import coil.memory.MemoryCache
import okhttp3.OkHttpClient
import com.beeregg2001.komorebi.data.SettingsRepository
import com.beeregg2001.komorebi.data.previewchannels.PreviewChannelSyncCoordinator
import com.beeregg2001.komorebi.data.watchnext.WatchNextSyncCoordinator
import com.beeregg2001.komorebi.data.worker.RecordSyncWorker
import com.beeregg2001.komorebi.ui.video.smb.SmbImageFetcher
import com.beeregg2001.komorebi.util.AppRestart
import dagger.hilt.android.HiltAndroidApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Named

@HiltAndroidApp
class MainApplication : Application(), Configuration.Provider, ImageLoaderFactory {

    @Inject internal lateinit var jellyfinHonoLink: dagger.Lazy<JellyfinHonoLink>
    @Inject internal lateinit var honoLinkClient: dagger.Lazy<HonoLinkClient>
    @Inject internal lateinit var honomiSessions: dagger.Lazy<com.beeregg2001.komorebi.data.auth.HonomiSessionStore>

    @Inject
    lateinit var workerFactory: HiltWorkerFactory

    @Inject
    lateinit var apiHttpClient: dagger.Lazy<OkHttpClient>

    @Inject
    @Named("image")
    lateinit var imageHttpClient: dagger.Lazy<OkHttpClient>

    @Inject
    lateinit var watchNextSync: dagger.Lazy<WatchNextSyncCoordinator>

    @Inject
    lateinit var previewChannelSync: dagger.Lazy<PreviewChannelSyncCoordinator>

    @Inject
    lateinit var settingsRepository: dagger.Lazy<SettingsRepository>

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val appImageLoader by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        ImageLoader.Builder(this)
            .okHttpClient {
                imageHttpClient.get()
            }
            .components {
                add(SmbImageFetcher.Factory(settingsRepository.get()))
            }
            .memoryCache {
                MemoryCache.Builder(this)
                    .maxSizeBytes(resolveImageMemoryCacheSizeBytes())
                    .build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(cacheDir.resolve(IMAGE_CACHE_DIRECTORY))
                    .maxSizeBytes(IMAGE_DISK_CACHE_SIZE_BYTES)
                    .build()
            }
            .crossfade(false)
            // Android 8.0/8.1 (e.g. HiSilicon bigfish) can SIGSEGV in native createBitmap
            // when decoding into Bitmap.Config.HARDWARE.
            .allowHardware(Build.VERSION.SDK_INT >= Build.VERSION_CODES.P)
            .build()
    }

    val channelLogoImageLoader: ImageLoader by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        appImageLoader.newBuilder()
            .memoryCache {
                MemoryCache.Builder(this)
                    .maxSizeBytes(CHANNEL_LOGO_MEMORY_CACHE_SIZE_BYTES)
                    .build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(cacheDir.resolve(CHANNEL_LOGO_CACHE_DIRECTORY))
                    .maxSizeBytes(CHANNEL_LOGO_DISK_CACHE_SIZE_BYTES)
                    .build()
            }
            .crossfade(false)
            .build()
    }

    // ★ 最新の WorkManager に合わせてプロパティとしてオーバーライドします
    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder()
            .setWorkerFactory(workerFactory)
            .build()

    override fun newImageLoader(): ImageLoader = appImageLoader

    override fun onCreate() {
        super.onCreate()
        com.beeregg2001.komorebi.data.api.jellyfin.JellyfinAuthHeader.initialize(this)
        if (AppRestart.isRestartProcess(this)) return
        val television = isTelevisionDevice()
        if (television) enableTelevisionComponents()
        HonoLinkRoute.install(honomiSessions, honoLinkClient, jellyfinHonoLink)
        HonoLinkPlugin.observe(this, honoLinkClient, jellyfinHonoLink, television)

        appScope.launch {
            runCatching {
                apiHttpClient.get()
                imageHttpClient.get()
            }
        }
        appScope.launch {
            delay(RECORD_SYNC_SCHEDULE_DELAY_MS)
            // バックグラウンド同期スケジュールを登録
            runCatching { RecordSyncWorker.schedule(this@MainApplication) }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && television) {
                runCatching { watchNextSync.get().start(appScope) }
                runCatching { previewChannelSync.get().start(appScope) }
            }
        }
    }

    private fun resolveImageMemoryCacheSizeBytes(): Int {
        val activityManager = getSystemService(ActivityManager::class.java)
        return if (activityManager != null) {
            computeImageMemoryCacheSizeBytes(
                isLowRamDevice = activityManager.isLowRamDevice,
                memoryClassMb = activityManager.memoryClass,
            )
        } else {
            LOW_RAM_IMAGE_MEMORY_CACHE_SIZE_BYTES
        }
    }

    internal companion object {
        const val RECORD_SYNC_SCHEDULE_DELAY_MS = 10_000L
        const val IMAGE_CACHE_DIRECTORY = "image_cache"
        const val LOW_RAM_IMAGE_MEMORY_CACHE_SIZE_BYTES = 12 * 1024 * 1024
        const val STANDARD_IMAGE_MEMORY_CACHE_SIZE_BYTES = 32 * 1024 * 1024
        const val MEDIUM_IMAGE_MEMORY_CACHE_SIZE_BYTES = 36 * 1024 * 1024
        const val HIGH_IMAGE_MEMORY_CACHE_SIZE_BYTES = 48 * 1024 * 1024
        const val IMAGE_DISK_CACHE_SIZE_BYTES = 32L * 1024 * 1024
        const val CHANNEL_LOGO_CACHE_DIRECTORY = "channel_logo_cache"
        const val CHANNEL_LOGO_MEMORY_CACHE_SIZE_BYTES = 4 * 1024 * 1024
        const val CHANNEL_LOGO_DISK_CACHE_SIZE_BYTES = 24L * 1024 * 1024

        internal fun computeImageMemoryCacheSizeBytes(
            isLowRamDevice: Boolean,
            memoryClassMb: Int,
        ): Int = when {
            isLowRamDevice || memoryClassMb <= 128 -> LOW_RAM_IMAGE_MEMORY_CACHE_SIZE_BYTES
            memoryClassMb >= 512 -> HIGH_IMAGE_MEMORY_CACHE_SIZE_BYTES
            memoryClassMb >= 256 -> MEDIUM_IMAGE_MEMORY_CACHE_SIZE_BYTES
            else -> STANDARD_IMAGE_MEMORY_CACHE_SIZE_BYTES
        }
    }
}
