package com.beeregg2001.komorebi.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.beeregg2001.komorebi.data.SettingsRepository
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinLyricLine
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinAudioVariant
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinPlaybackMethod
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinQueueItem
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinServerConfig
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinVodItem
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinVodPlaybackInfo
import com.beeregg2001.komorebi.data.api.jellyfin.toServerConfig
import com.beeregg2001.komorebi.data.repository.jellyfin.JellyfinClientRepository
import com.beeregg2001.komorebi.data.repository.jellyfin.JellyfinQueueResumeRepository
import com.beeregg2001.komorebi.data.repository.jellyfin.JellyfinQueueResume
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.Locale
import javax.inject.Inject

/**
 * ViewModel for Jellyfin audio playback, lyrics fetching/caching, favorite toggling,
 * and Jellyfin session lifecycle reporting.
 */
@HiltViewModel
class JellyfinAudioPlayerViewModel internal constructor(
    private val jellyfinRepository: JellyfinClientRepository,
    private val settingsRepository: SettingsRepository,
    private val reportDispatcher: CoroutineDispatcher,
    private val resumeRepository: JellyfinQueueResumeRepository,
) : ViewModel() {

    @Inject
    constructor(
        jellyfinRepository: JellyfinClientRepository,
        settingsRepository: SettingsRepository,
        resumeRepository: JellyfinQueueResumeRepository,
    ) : this(
        jellyfinRepository = jellyfinRepository,
        settingsRepository = settingsRepository,
        reportDispatcher = Dispatchers.IO,
        resumeRepository = resumeRepository,
    )

    private val _playbackInfo = MutableStateFlow<JellyfinVodPlaybackInfo?>(null)
    val playbackInfo: StateFlow<JellyfinVodPlaybackInfo?> = _playbackInfo.asStateFlow()

    private val _serverConfig = MutableStateFlow(JellyfinServerConfig())
    val serverConfig: StateFlow<JellyfinServerConfig> = _serverConfig.asStateFlow()

    private val _isResolving = MutableStateFlow(false)
    val isResolving: StateFlow<Boolean> = _isResolving.asStateFlow()

    private val _errorMessage = MutableStateFlow<String?>(null)
    val errorMessage: StateFlow<String?> = _errorMessage.asStateFlow()

    private val _lyrics = MutableStateFlow<List<JellyfinLyricLine>>(emptyList())
    val lyrics: StateFlow<List<JellyfinLyricLine>> = _lyrics.asStateFlow()

    private val _isLyricsLoading = MutableStateFlow(false)
    val isLyricsLoading: StateFlow<Boolean> = _isLyricsLoading.asStateFlow()

    private val _activeTrackId = MutableStateFlow<String?>(null)
    val activeTrackId: StateFlow<String?> = _activeTrackId.asStateFlow()

    private val _favoriteOverrides = MutableStateFlow<Map<String, Boolean>>(emptyMap())
    val favoriteOverrides: StateFlow<Map<String, Boolean>> = _favoriteOverrides.asStateFlow()

    private val reportScope = CoroutineScope(NonCancellable + reportDispatcher)
    private var reportedQueue: List<JellyfinQueueItem> = emptyList()
    private var reportedPlaylistItemId: String? = null

    fun setPlaybackQueue(queue: List<JellyfinVodItem>, currentIndex: Int) {
        reportedQueue = queue.mapIndexed { index, item -> JellyfinQueueItem(item.id, "queue-$index") }
        reportedPlaylistItemId = reportedQueue.getOrNull(currentIndex)?.playlistItemId
    }

    fun saveResume(config: JellyfinServerConfig, queue: List<JellyfinVodItem>, original: List<JellyfinVodItem>, index: Int, positionMs: Long, repeatMode: String, shuffled: Boolean) {
        if (config.isReady && index in queue.indices) resumeRepository.scheduleWrite(config, JellyfinQueueResume(queue.map { it.id }, index, positionMs, repeatMode, shuffled, original.map { it.id }))
    }
    val resumeFailures = resumeRepository.failures

    suspend fun saveQueueAsPlaylist(name: String, queue: List<JellyfinVodItem>): Result<Unit> {
        val config = settingsRepository.jellyfinSettingsSnapshot().toServerConfig()
        return jellyfinRepository.saveQueueAsPlaylist(config, name, queue.map { it.id })
    }

    fun syncSessionQueue(config: JellyfinServerConfig) {
        val queue = reportedQueue
        reportScope.launch { jellyfinRepository.syncSessionQueue(config, queue) }
    }

    private val lyricsCache = object : LinkedHashMap<String, List<JellyfinLyricLine>>(32, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, List<JellyfinLyricLine>>?): Boolean =
            size > MAX_CACHED_LYRICS
    }

    private var resolveJob: Job? = null
    private var lyricsJob: Job? = null
    private var resolveToken: Long = 0L
    private var lyricsToken: Long = 0L

    fun getImageUrl(
        itemId: String,
        maxWidth: Int = 600,
        maxHeight: Int = 600,
        imageType: String = "Primary",
    ): String = jellyfinRepository.getItemImageUrl(
        config = _serverConfig.value,
        itemId = itemId,
        imageType = imageType,
        maxWidth = maxWidth,
        maxHeight = maxHeight,
    )

    fun getArtworkUrl(
        item: JellyfinVodItem,
        maxWidth: Int = 600,
        maxHeight: Int = 600,
    ): String = getImageUrl(
        itemId = item.effectiveArtworkItemId,
        maxWidth = maxWidth,
        maxHeight = maxHeight,
        imageType = "Primary",
    )

    fun isFavorite(item: JellyfinVodItem): Boolean =
        _favoriteOverrides.value[item.id] ?: item.isFavorite

    suspend fun getAudioVariant(item: JellyfinVodItem): JellyfinAudioVariant? {
        val albumId = item.albumId ?: return null
        val config = settingsRepository.jellyfinSettingsSnapshot().toServerConfig()
        return jellyfinRepository.getAudioVariant(config, item.id, albumId).getOrNull()
    }

    suspend fun getArtistLogoUrl(item: JellyfinVodItem): String? {
        val artistName = item.artists.firstOrNull() ?: item.albumArtist ?: return null
        val config = settingsRepository.jellyfinSettingsSnapshot().toServerConfig()
        val artists = jellyfinRepository.getMusicArtists(config, searchTerm = artistName, limit = 20).getOrNull()?.items ?: return null
        val artist = artists.firstOrNull { it.name.equals(artistName, ignoreCase = true) && it.hasLogoImage } ?: return null
        return jellyfinRepository.getItemImageUrl(config, artist.logoItemId ?: artist.id, "Logo", 240, 96)
    }

    fun loadTrack(item: JellyfinVodItem, startPositionMs: Long = 0L) {
        _activeTrackId.value = item.id
        resolvePlayback(item, startPositionMs)
        loadLyrics(item)
    }

    fun resolvePlayback(item: JellyfinVodItem, startPositionMs: Long = 0L) {
        resolveJob?.cancel()
        val token = ++resolveToken
        _activeTrackId.value = item.id
        _playbackInfo.value = null
        _errorMessage.value = null
        _isResolving.value = true

        resolveJob = viewModelScope.launch {
            try {
                val config = settingsRepository.jellyfinSettingsSnapshot().toServerConfig()
                if (token != resolveToken) return@launch
                _serverConfig.value = config

                if (!config.isReady) {
                    _errorMessage.value = "Jellyfin の接続設定が完了していません。"
                    _isResolving.value = false
                    return@launch
                }

                val startTicks = startPositionMs.coerceAtLeast(0L) * JellyfinVodItem.TICKS_PER_MS
                val result = jellyfinRepository.resolveAudioPlayback(config, item.id, startTicks)
                if (token != resolveToken) return@launch

                result
                    .onSuccess { info ->
                        _playbackInfo.value = info
                        _errorMessage.value = null
                    }
                    .onFailure { err ->
                        _errorMessage.value = err.message ?: "再生情報の取得に失敗しました。"
                    }
                _isResolving.value = false
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                if (token == resolveToken) {
                    _errorMessage.value = e.message ?: "再生情報の取得に失敗しました。"
                    _isResolving.value = false
                }
            }
        }
    }

    fun loadLyrics(item: JellyfinVodItem) {
        lyricsJob?.cancel()
        val token = ++lyricsToken

        val cached = lyricsCache[item.id]
        if (cached != null) {
            _lyrics.value = cached
            _isLyricsLoading.value = false
            return
        }

        _lyrics.value = emptyList()
        _isLyricsLoading.value = true

        lyricsJob = viewModelScope.launch {
            try {
                val config = settingsRepository.jellyfinSettingsSnapshot().toServerConfig()
                if (token != lyricsToken) return@launch
                _serverConfig.value = config

                if (!config.isReady) {
                    _lyrics.value = emptyList()
                    _isLyricsLoading.value = false
                    return@launch
                }

                val lines = jellyfinRepository.getAudioLyrics(config, item.id).getOrThrow()
                if (token != lyricsToken) return@launch
                val annotated = if (lines.isEmpty()) lines else jellyfinRepository.annotateLyrics(config, lines).getOrElse {
                    if (it is CancellationException) throw it
                    lines
                }
                if (token != lyricsToken) return@launch
                lyricsCache[item.id] = annotated
                _lyrics.value = annotated
                _isLyricsLoading.value = false
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Exception) {
                if (token == lyricsToken) {
                    _lyrics.value = emptyList()
                    _isLyricsLoading.value = false
                }
            }
        }
    }

    fun toggleFavorite(
        item: JellyfinVodItem,
        onToast: (String) -> Unit = {},
    ) {
        val previous = isFavorite(item)
        val desired = !previous
        _favoriteOverrides.update { it + (item.id to desired) }

        viewModelScope.launch {
            val config = settingsRepository.jellyfinSettingsSnapshot().toServerConfig()
            _serverConfig.value = config
            if (!config.isReady) {
                _favoriteOverrides.update { it + (item.id to previous) }
                onToast("Jellyfin の接続設定が完了していません。")
                return@launch
            }

            jellyfinRepository.setItemFavorite(config, item.id, desired)
                .onSuccess { confirmed ->
                    _favoriteOverrides.update { it + (item.id to confirmed) }
                    onToast(if (confirmed) "お気に入りに追加しました" else "お気に入りから削除しました")
                }
                .onFailure { err ->
                    _favoriteOverrides.update { it + (item.id to previous) }
                    val detail = err.message?.takeIf { it.isNotBlank() }?.let { ": $it" }.orEmpty()
                    onToast("お気に入りの更新に失敗しました$detail")
                }
        }
    }

    fun reportPlaybackStarted(
        config: JellyfinServerConfig,
        info: JellyfinVodPlaybackInfo,
        positionMs: Long,
        isPaused: Boolean = false,
    ) {
        if (!config.isReady) return
        val queue = reportedQueue
        val playlistItemId = reportedPlaylistItemId
        reportScope.launch {
            jellyfinRepository.reportPlaybackStarted(
                config = config,
                itemId = info.itemId,
                mediaSourceId = info.mediaSourceId,
                playSessionId = info.playSessionId,
                positionTicks = positionMs.coerceAtLeast(0L) * JellyfinVodItem.TICKS_PER_MS,
                playMethod = info.playMethod,
                isPaused = isPaused,
                queue = queue,
                playlistItemId = playlistItemId,
            )
            jellyfinRepository.syncSessionQueue(config, queue)
        }
    }

    fun reportPlaybackProgress(
        config: JellyfinServerConfig,
        info: JellyfinVodPlaybackInfo,
        positionMs: Long,
        isPaused: Boolean,
    ) {
        if (!config.isReady) return
        val queue = reportedQueue
        val playlistItemId = reportedPlaylistItemId
        reportScope.launch {
            jellyfinRepository.reportPlaybackProgress(
                config = config,
                itemId = info.itemId,
                mediaSourceId = info.mediaSourceId,
                playSessionId = info.playSessionId,
                positionTicks = positionMs.coerceAtLeast(0L) * JellyfinVodItem.TICKS_PER_MS,
                isPaused = isPaused,
                playMethod = info.playMethod,
                queue = queue,
                playlistItemId = playlistItemId,
            )
        }
    }

    fun reportPlaybackStopped(
        config: JellyfinServerConfig,
        info: JellyfinVodPlaybackInfo,
        positionMs: Long,
    ) {
        if (!config.isReady) return
        reportScope.launch {
            jellyfinRepository.reportPlaybackStopped(
                config = config,
                itemId = info.itemId,
                mediaSourceId = info.mediaSourceId,
                playSessionId = info.playSessionId,
                positionTicks = positionMs.coerceAtLeast(0L) * JellyfinVodItem.TICKS_PER_MS,
            )
        }
    }

    companion object {
        private const val MAX_CACHED_LYRICS = 50
    }
}

/**
 * Formats a concise 10-foot audio quality badge such as `DirectPlay · FLAC 24bit/96kHz`
 * or `Transcode · AAC 320kbps`.
 */
fun formatAudioSpecBadge(
    track: JellyfinVodItem,
    playbackInfo: JellyfinVodPlaybackInfo?,
): String {
    val stream = playbackInfo?.audioStreams?.firstOrNull()
    val isTranscode = playbackInfo?.playMethod == JellyfinPlaybackMethod.TRANSCODE
    val methodLabel = when (playbackInfo?.playMethod) {
        JellyfinPlaybackMethod.DIRECT_PLAY -> "DirectPlay"
        JellyfinPlaybackMethod.DIRECT_STREAM -> "DirectStream"
        JellyfinPlaybackMethod.TRANSCODE -> "Transcode"
        null -> null
    }
    val codec = when {
        stream?.codec != null -> stream.codec
        isTranscode -> "aac"
        else -> track.audioCodec
    }?.trim()?.takeIf { it.isNotEmpty() }?.uppercase(Locale.ROOT)
    val bitDepth = if (stream != null || isTranscode) stream?.bitDepth else track.bitDepth
    val sampleRate = if (stream != null || isTranscode) stream?.sampleRate else track.sampleRate
    val bitRate = if (stream != null || isTranscode) stream?.bitRate else track.audioBitrate

    val rateLabel = sampleRate?.takeIf { it > 0 }?.let { hz ->
        if (hz % 1000 == 0) {
            "${hz / 1000}kHz"
        } else {
            val khz = hz / 1000.0
            String.format(Locale.ROOT, "%.1fkHz", khz)
        }
    }

    val fidelity = when {
        bitDepth != null && bitDepth > 0 && rateLabel != null -> "${bitDepth}bit/$rateLabel"
        rateLabel != null -> rateLabel
        bitRate != null && bitRate > 0 -> "${(bitRate / 1000).coerceAtLeast(1)}kbps"
        else -> null
    }

    val specPart = listOfNotNull(codec, fidelity).joinToString(" ")
    return listOfNotNull(
        methodLabel,
        specPart.takeIf { it.isNotBlank() },
    ).joinToString(" · ")
}
