package com.beeregg2001.komorebi.ui.live

import com.beeregg2001.komorebi.media.live.LiveChannelSessionCoordinator
import com.beeregg2001.komorebi.media.live.LiveChannelSessionToken
import com.beeregg2001.komorebi.media.live.LiveJikkyoManager
import com.beeregg2001.komorebi.media.live.LivePlaybackSlot

import androidx.lifecycle.ViewModel
import com.beeregg2001.komorebi.data.model.Channel
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject

@HiltViewModel
class TifJikkyoViewModel @Inject constructor(private val manager: LiveJikkyoManager) : ViewModel() {
    private val sessions = LiveChannelSessionCoordinator()
    val comments = manager.liveComments

    private var activeToken: LiveChannelSessionToken? = null

    fun start(channel: Channel): LiveChannelSessionToken {
        val token = sessions.begin(LivePlaybackSlot.MAIN, channel.id)
        activeToken = token
        manager.startJikkyo(channel, null, token, sessions::isCurrent)
        return token
    }

    fun stop() {
        val token = activeToken
        activeToken = null
        sessions.end(LivePlaybackSlot.MAIN)
        manager.stopJikkyo(token)
    }

    override fun onCleared() {
        super.onCleared()
        val token = activeToken
        activeToken = null
        sessions.end(LivePlaybackSlot.MAIN)
        if (token != null) {
            manager.stopJikkyo(token)
        }
    }
}
