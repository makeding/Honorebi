package com.beeregg2001.komorebi.data.repository

import android.content.Context
import androidx.annotation.Keep
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinServerConfig
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinVodItem
import com.beeregg2001.komorebi.data.model.EpgProgram
import com.beeregg2001.komorebi.util.SharedGson
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Singleton

@Keep
data class JellyfinHomeFeedSnapshot(
    val configKey: String,
    val savedAtMs: Long,
    val resumeItems: List<JellyfinVodItem> = emptyList(),
    val latestItems: List<JellyfinVodItem> = emptyList(),
    val recentAudioItems: List<JellyfinVodItem> = emptyList(),
)

@Keep
data class GenrePickupCachedItem(
    val program: EpgProgram,
    val channelName: String,
)

@Keep
data class GenrePickupSnapshot(
    val cacheKey: String,
    val timeSlot: String,
    val savedAtMs: Long,
    val items: List<GenrePickupCachedItem> = emptyList(),
)

@Singleton
class HomeSnapshotCache @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private val cacheDir by lazy {
        File(context.cacheDir, "home_snapshots").apply { mkdirs() }
    }
    private val jellyfinFile by lazy { File(cacheDir, "jellyfin_home_feed.json") }
    private val genrePickupFile by lazy { File(cacheDir, "genre_pickup.json") }

    suspend fun loadJellyfinFeed(config: JellyfinServerConfig): JellyfinHomeFeedSnapshot? =
        withContext(Dispatchers.IO) {
            val expectedKey = jellyfinConfigKey(config)
            readJson(jellyfinFile, JellyfinHomeFeedSnapshot::class.java)
                ?.takeIf { it.configKey == expectedKey }
        }

    suspend fun saveJellyfinFeed(
        config: JellyfinServerConfig,
        resumeItems: List<JellyfinVodItem>,
        latestItems: List<JellyfinVodItem>,
        recentAudioItems: List<JellyfinVodItem>,
    ) = withContext(Dispatchers.IO) {
        writeJson(
            jellyfinFile,
            JellyfinHomeFeedSnapshot(
                configKey = jellyfinConfigKey(config),
                savedAtMs = System.currentTimeMillis(),
                resumeItems = resumeItems,
                latestItems = latestItems,
                recentAudioItems = recentAudioItems,
            ),
        )
    }

    suspend fun clearJellyfinFeed() = withContext(Dispatchers.IO) {
        runCatching { if (jellyfinFile.exists()) jellyfinFile.delete() }
    }

    suspend fun loadGenrePickup(cacheKey: String, maxAgeMs: Long = GENRE_PICKUP_MAX_AGE_MS): GenrePickupSnapshot? =
        withContext(Dispatchers.IO) {
            val now = System.currentTimeMillis()
            readJson(genrePickupFile, GenrePickupSnapshot::class.java)
                ?.takeIf { it.cacheKey == cacheKey && (now - it.savedAtMs) in 0..maxAgeMs }
        }

    suspend fun saveGenrePickup(
        cacheKey: String,
        timeSlot: String,
        items: List<Pair<EpgProgram, String>>,
    ) = withContext(Dispatchers.IO) {
        writeJson(
            genrePickupFile,
            GenrePickupSnapshot(
                cacheKey = cacheKey,
                timeSlot = timeSlot,
                savedAtMs = System.currentTimeMillis(),
                items = items.map { (program, channelName) ->
                    GenrePickupCachedItem(program = program, channelName = channelName)
                },
            ),
        )
    }

    private fun jellyfinConfigKey(config: JellyfinServerConfig): String {
        val raw = "${config.normalizedUrl}|${config.userId.trim()}|${config.accessToken.trim()}"
        val digest = MessageDigest.getInstance("SHA-256").digest(raw.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    private fun <T> readJson(file: File, clazz: Class<T>): T? =
        runCatching {
            if (!file.exists()) return null
            SharedGson.instance.fromJson(file.readText(Charsets.UTF_8), clazz)
        }.getOrNull()

    private fun writeJson(file: File, value: Any) {
        runCatching {
            val parent = file.parentFile ?: return
            if (!parent.exists()) parent.mkdirs()
            val tmp = File(parent, "${file.name}.tmp")
            tmp.writeText(SharedGson.instance.toJson(value), Charsets.UTF_8)
            if (!tmp.renameTo(file)) {
                file.writeText(tmp.readText(Charsets.UTF_8), Charsets.UTF_8)
                tmp.delete()
            }
        }
    }

    companion object {
        const val GENRE_PICKUP_MAX_AGE_MS = 6L * 60L * 60L * 1000L
    }
}
