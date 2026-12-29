package moe.huggy.honorebi.media.session

import com.beeregg2001.komorebi.media.session.PlaybackTarget

interface PlaybackSelection {
    val playbackTarget: PlaybackTarget
    val isPlaybackActive: Boolean
    val livePlayback: PlaybackTarget.Live?
    val recordedPlayback: PlaybackTarget.Recorded?
    val smbPlayback: PlaybackTarget.Smb?
    val jellyfinPlayback: PlaybackTarget.Jellyfin?
    val jellyfinAudioPlayback: PlaybackTarget.JellyfinAudio?
}
