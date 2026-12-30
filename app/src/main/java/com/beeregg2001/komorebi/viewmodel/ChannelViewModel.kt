package com.beeregg2001.komorebi.viewmodel

import android.os.Build
import androidx.annotation.RequiresApi
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.beeregg2001.komorebi.data.mapper.KonomiDataMapper
import com.beeregg2001.komorebi.data.model.*
import com.beeregg2001.komorebi.data.repository.AppContentStore
import com.beeregg2001.komorebi.data.repository.ChannelLogoCache
import com.beeregg2001.komorebi.data.repository.KonomiRepository
import com.beeregg2001.komorebi.data.repository.WatchHistoryRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import javax.inject.Inject

@RequiresApi(Build.VERSION_CODES.O)
@HiltViewModel
class ChannelViewModel @Inject constructor(
    private val watchHistoryRepository: WatchHistoryRepository,
    private val channelLogoCache: ChannelLogoCache,
    private val appContentStore: AppContentStore,
    private val konomiRepository: KonomiRepository,
    private val nhkExclusionRepository: com.beeregg2001.komorebi.data.repository.NHKExclusionRepository,
) : ViewModel() {

    val pinnedChannelIds: StateFlow<List<String>> = konomiRepository.pinnedChannelIds

    fun refreshPinnedChannels() {
        viewModelScope.launch {
            konomiRepository.refreshPinnedChannels()
        }
    }

    fun togglePinnedChannel(channelId: String) {
        viewModelScope.launch {
            konomiRepository.togglePinnedChannel(channelId)
        }
    }

    val isLoading: StateFlow<Boolean> = appContentStore.isChannelsLoading

    val isRecovering: StateFlow<Boolean> = appContentStore.isChannelsRecovering

    val liveRows: StateFlow<List<LiveRowState>> = appContentStore.liveRows

    val groupedChannels: StateFlow<Map<String, List<Channel>>> = appContentStore.groupedChannels

    /**
     * Recently watched stations in history order, enriched with the current EPG data whenever
     * the station is still present in the live channel catalogue.
     */
    val lastWatchedChannels: StateFlow<List<Channel>> =
        combine(watchHistoryRepository.getLastChannels(), groupedChannels, nhkExclusionRepository.state) { history, grouped, exclusion ->
            if (!exclusion.isLoaded) return@combine emptyList()
            val liveChannels = grouped.values.flatten()
            val byId = liveChannels.associateBy { it.id }
            val byNetworkService = liveChannels.associateBy { it.networkId to it.serviceId }
            history.mapNotNull { entity ->
                val matched = if (entity.channelId.startsWith("tif:")) {
                    byId[entity.channelId]
                } else {
                    byNetworkService[entity.networkId to entity.serviceId]
                }
                matched ?: if (entity.channelId.startsWith("tif:")) null else Channel(
                    id = entity.channelId,
                    displayChannelId = entity.channelId,
                    name = entity.name,
                    channelNumber = entity.channelNumber.orEmpty(),
                    networkId = entity.networkId,
                    serviceId = entity.serviceId,
                    type = entity.type,
                    isWatchable = true,
                    isDisplay = true,
                    programPresent = null,
                    programFollowing = null,
                    remocon_Id = 0
                )
            }.filterNot(nhkExclusionRepository::isExcluded)
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList()
        )

    val recentRecordings: StateFlow<List<RecordedProgram>> = appContentStore.recentRecordings

    val isRecordingLoading: StateFlow<Boolean> = appContentStore.isRecordingsLoading

    val connectionError: StateFlow<Boolean> = appContentStore.connectionError

    /** Safe, user-facing reason for the last channel failure (code + HTTP status only). */
    val channelError: StateFlow<String?> = appContentStore.channelError

    val sourceErrors: StateFlow<Map<String, String?>> = appContentStore.sourceErrors

    val channelLogoUrls: StateFlow<Map<String, String>> = channelLogoCache.channelLogoUrls

    private val _selectedLiveGenreId = MutableStateFlow<String?>(null)
    val selectedLiveGenreId: StateFlow<String?> = _selectedLiveGenreId.asStateFlow()

    private val _lastFocusedLiveChannelId = MutableStateFlow<String?>(null)
    val lastFocusedLiveChannelId: StateFlow<String?> = _lastFocusedLiveChannelId.asStateFlow()

    fun selectLiveGenre(genreId: String?) {
        _selectedLiveGenreId.value = genreId
    }

    fun setLastFocusedLiveChannelId(channelId: String) {
        _lastFocusedLiveChannelId.value = channelId
    }

    fun setLiveOverlayPollingActive(active: Boolean) {
        appContentStore.setLiveOverlayPollingActive(active)
    }

    @RequiresApi(Build.VERSION_CODES.O)
    fun fetchChannels(afterNetworkRecovery: Boolean = false) {
        appContentStore.refreshChannels(afterNetworkRecovery)
    }

    @RequiresApi(Build.VERSION_CODES.O)
    fun refreshChannelsForOpen() {
        appContentStore.refreshChannels(afterNetworkRecovery = false, queueIfRunning = true)
    }

    fun findChannelForOpen(displayChannelId: String): Channel? =
        appContentStore.findChannelForOpen(displayChannelId)

    @RequiresApi(Build.VERSION_CODES.O)
    fun refreshChannelsIfStale() {
        appContentStore.refreshChannelsIfStale()
    }

    suspend fun lastWatchedChannelIdOnce(): String? {
        nhkExclusionRepository.state.first { it.isLoaded }
        val entities = watchHistoryRepository.getLastChannels().first()
        val liveIds = groupedChannels.value.values.flatten().map { it.id }.toSet()
        return entities.filter { !it.channelId.startsWith("tif:") || it.channelId in liveIds }.map { entity ->
            Channel(
                id = entity.channelId,
                name = entity.name,
                type = entity.type,
                channelNumber = entity.channelNumber ?: "",
                displayChannelId = entity.channelId,
                networkId = entity.networkId,
                serviceId = entity.serviceId,
                isWatchable = true,
                isDisplay = true,
                programPresent = null,
                programFollowing = null,
                remocon_Id = 0,
            )
        }.filterNot(nhkExclusionRepository::isExcluded).firstOrNull()?.id
    }

    fun setNetworkAvailable(available: Boolean) = appContentStore.setNetworkAvailable(available)

    fun resumeInterruptedRefreshes() = appContentStore.resumeInterruptedRefreshes()

    fun refreshAfterRecovery() {
        appContentStore.refreshAfterRecovery()
    }

    fun onPhysicalNetworkRestored() {
        appContentStore.onPhysicalNetworkRestored()
    }

    fun setAppAwake(awake: Boolean) {
        appContentStore.setAppAwake(awake)
    }

    fun fetchRecentRecordings() {
        appContentStore.refreshRecentRecordings()
    }

    @RequiresApi(Build.VERSION_CODES.O)
    fun startPolling() {
        appContentStore.setLauncherPollingActive(true)
    }

    fun stopPolling() {
        appContentStore.setLauncherPollingActive(false)
    }

    fun saveToHistory(program: RecordedProgram) {
        viewModelScope.launch {
            val entity = KonomiDataMapper.toEntity(program)
            watchHistoryRepository.saveToLocalHistory(entity)
        }
    }

    fun prefetchChannelLogoUrls(channels: Collection<Channel>) {
        viewModelScope.launch(Dispatchers.IO) {
            channelLogoCache.prefetchChannelLogoUrls(channels)
        }
    }

    suspend fun getChannelLogoUrl(channel: Channel): String =
        channelLogoCache.getChannelLogoUrl(channel)

    suspend fun getChannelLogoUrl(channelId: String): String =
        channelLogoCache.getChannelLogoUrl(channelId)
}
