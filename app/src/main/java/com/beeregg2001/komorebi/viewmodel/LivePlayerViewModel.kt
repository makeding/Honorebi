package com.beeregg2001.komorebi.viewmodel

import android.content.Context
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.beeregg2001.komorebi.data.SettingsRepository
import com.beeregg2001.komorebi.data.repository.ChannelLogoCache
import com.beeregg2001.komorebi.data.repository.WatchHistoryRepository
import com.beeregg2001.komorebi.media.playback.PlaybackQualityCatalog
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import com.beeregg2001.komorebi.media.live.LiveJikkyoManager
import moe.huggy.honorebi.media.live.LivePlaybackSession
import com.beeregg2001.komorebi.media.live.LivePlaybackSourceResolver
import okhttp3.OkHttpClient

@RequiresApi(Build.VERSION_CODES.O)
@HiltViewModel
class LivePlayerViewModel @Inject constructor(
    @ApplicationContext context: Context,
    settingsRepository: SettingsRepository,
    @javax.inject.Named("access") accessHttpClient: OkHttpClient,
    livePlaybackSourceResolver: LivePlaybackSourceResolver,
    channelLogoCache: ChannelLogoCache,
    playbackQualityCatalog: PlaybackQualityCatalog,
    liveJikkyoManager: LiveJikkyoManager,
    nhkExclusionRepository: com.beeregg2001.komorebi.data.repository.NHKExclusionRepository,
    watchHistoryRepository: WatchHistoryRepository,
    konomiRepository: com.beeregg2001.komorebi.data.repository.KonomiRepository,
) : ViewModel() {
    val session = LivePlaybackSession(
        viewModelScope, context, settingsRepository, accessHttpClient, livePlaybackSourceResolver,
        channelLogoCache, playbackQualityCatalog, liveJikkyoManager, nhkExclusionRepository,
        watchHistoryRepository, konomiRepository,
    )

    override fun onCleared() {
        session.close()
    }
}
