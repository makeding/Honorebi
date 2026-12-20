package com.beeregg2001.komorebi.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.beeregg2001.komorebi.data.SettingsRepository
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinServerConfig
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinVodItem
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinVodPlaybackInfo
import com.beeregg2001.komorebi.data.api.jellyfin.toServerConfig
import com.beeregg2001.komorebi.data.repository.jellyfin.JellyfinClientRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class JellyfinPlayerViewModel @Inject constructor(
    private val jellyfinRepository: JellyfinClientRepository,
    private val settingsRepository: SettingsRepository,
) : ViewModel() {

    private val _playbackInfo = MutableStateFlow<JellyfinVodPlaybackInfo?>(null)
    val playbackInfo: StateFlow<JellyfinVodPlaybackInfo?> = _playbackInfo.asStateFlow()

    private val _serverConfig = MutableStateFlow(JellyfinServerConfig())
    val serverConfig: StateFlow<JellyfinServerConfig> = _serverConfig.asStateFlow()

    private val _isResolving = MutableStateFlow(false)
    val isResolving: StateFlow<Boolean> = _isResolving.asStateFlow()

    private val _errorMessage = MutableStateFlow<String?>(null)
    val errorMessage: StateFlow<String?> = _errorMessage.asStateFlow()

    private val _seriesEpisodes = MutableStateFlow<Pair<String, List<JellyfinVodItem>>?>(null)
    val seriesEpisodes: StateFlow<Pair<String, List<JellyfinVodItem>>?> = _seriesEpisodes.asStateFlow()

    private var seriesEpisodesJob: Job? = null

    private val reportScope = CoroutineScope(NonCancellable + Dispatchers.IO)

    fun getImageUrl(
        itemId: String,
        imageType: String = "Logo",
        maxWidth: Int = 560,
        maxHeight: Int = 160,
    ): String = jellyfinRepository.getItemImageUrl(
        config = _serverConfig.value,
        itemId = itemId,
        imageType = imageType,
        maxWidth = maxWidth,
        maxHeight = maxHeight,
    )

    fun resolvePlayback(item: JellyfinVodItem, startPositionMs: Long) {
        _playbackInfo.value = null
        _errorMessage.value = null
        _isResolving.value = true
        viewModelScope.launch {
            val config = settingsRepository.jellyfinSettingsSnapshot().toServerConfig()
            _serverConfig.value = config
            if (!config.isReady) {
                _errorMessage.value = "Jellyfin の接続設定が完了していません。"
                _isResolving.value = false
                return@launch
            }
            val startTicks = (startPositionMs.coerceAtLeast(0L)) * JellyfinVodItem.TICKS_PER_MS
            jellyfinRepository.resolveVodPlayback(config, item.id, startTicks)
                .onSuccess { info ->
                    _playbackInfo.value = info
                    _errorMessage.value = null
                }
                .onFailure { err ->
                    _errorMessage.value = err.message ?: "再生情報の取得に失敗しました。"
                }
            _isResolving.value = false
        }
    }

    fun ensureSeriesEpisodes(seriesId: String?) {
        val cleanSeriesId = seriesId?.trim().orEmpty()
        if (cleanSeriesId.isEmpty()) {
            seriesEpisodesJob?.cancel()
            _seriesEpisodes.value = null
            return
        }
        val current = _seriesEpisodes.value
        if (current != null && current.first == cleanSeriesId && current.second.isNotEmpty()) {
            return
        }
        seriesEpisodesJob?.cancel()
        seriesEpisodesJob = viewModelScope.launch {
            val config = settingsRepository.jellyfinSettingsSnapshot().toServerConfig()
            if (!config.isReady) return@launch
            jellyfinRepository.getEpisodes(config, cleanSeriesId)
                .onSuccess { eps ->
                    if (eps.isNotEmpty()) {
                        _seriesEpisodes.value = cleanSeriesId to eps
                    }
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
        reportScope.launch {
            jellyfinRepository.reportPlaybackStarted(
                config = config,
                itemId = info.itemId,
                mediaSourceId = info.mediaSourceId,
                playSessionId = info.playSessionId,
                positionTicks = positionMs.coerceAtLeast(0L) * JellyfinVodItem.TICKS_PER_MS,
                playMethod = info.playMethod,
                isPaused = isPaused,
            )
        }
    }

    fun reportPlaybackProgress(
        config: JellyfinServerConfig,
        info: JellyfinVodPlaybackInfo,
        positionMs: Long,
        isPaused: Boolean,
    ) {
        if (!config.isReady) return
        reportScope.launch {
            jellyfinRepository.reportPlaybackProgress(
                config = config,
                itemId = info.itemId,
                mediaSourceId = info.mediaSourceId,
                playSessionId = info.playSessionId,
                positionTicks = positionMs.coerceAtLeast(0L) * JellyfinVodItem.TICKS_PER_MS,
                isPaused = isPaused,
                playMethod = info.playMethod,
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
}
