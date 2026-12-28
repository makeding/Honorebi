package com.beeregg2001.komorebi.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.beeregg2001.komorebi.data.remote.HonomiRemoteControlClient
import com.beeregg2001.komorebi.data.remote.JellyfinRemoteControlClient
import com.beeregg2001.komorebi.data.repository.jellyfin.JellyfinClientRepository
import com.beeregg2001.komorebi.data.SettingsRepository
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinVodItem
import com.beeregg2001.komorebi.data.api.jellyfin.toServerConfig
import com.beeregg2001.komorebi.media.SleepTimerManager
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject

@HiltViewModel
class RemoteControlViewModel @Inject constructor(
    val client: HonomiRemoteControlClient,
    val jellyfinClient: JellyfinRemoteControlClient,
    val jellyfinRepository: JellyfinClientRepository,
    val settingsRepository: SettingsRepository,
    val sleepTimerManager: SleepTimerManager,
) : ViewModel() {
    init {
        client.start(viewModelScope)
        jellyfinClient.start(viewModelScope)
    }

    suspend fun resolveJellyfinItems(ids: List<String>): List<JellyfinVodItem> {
        val config = settingsRepository.jellyfinSettingsSnapshot().toServerConfig()
        val result = mutableListOf<JellyfinVodItem>()
        val requested = if (ids.size == 1) listOf(jellyfinRepository.getRemoteItem(config, ids.single()).getOrThrow())
            else jellyfinRepository.getRemoteItems(config, ids).getOrThrow()
        for (item in requested) {
            when {
                item.isSeries -> result += jellyfinRepository.getEpisodes(config, item.id).getOrThrow()
                item.isSeason -> result += jellyfinRepository.getEpisodes(config, requireNotNull(item.seriesId), item.id).getOrThrow()
                item.isPlaylist -> {
                    var offset = 0
                    do {
                        val page = jellyfinRepository.getPlaylistItems(config, item.id, offset, 200).getOrThrow()
                        result += page
                        offset += page.size
                    } while (page.size == 200)
                }
                item.isMusicAlbum || item.isMusicArtist -> {
                    var offset = 0
                    do {
                        val page = jellyfinRepository.getMusicItems(
                            config, itemTypes = listOf(JellyfinVodItem.TYPE_AUDIO),
                            albumIds = if (item.isMusicAlbum) listOf(item.id) else emptyList(),
                            artistIds = if (item.isMusicArtist) listOf(item.id) else emptyList(),
                            sortBy = "ParentIndexNumber,IndexNumber", startIndex = offset, limit = 200,
                        ).getOrThrow()
                        result += page.items
                        offset += page.items.size
                    } while (page.items.isNotEmpty() && offset < page.totalRecordCount)
                }
                else -> result += item
            }
        }
        return result
    }
}
