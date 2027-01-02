package moe.huggy.honorebi.ui.player

import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinVodItem
import com.beeregg2001.komorebi.data.model.Channel
import com.beeregg2001.komorebi.data.model.RecordedProgram
import com.beeregg2001.komorebi.data.smb.SmbItem

import com.beeregg2001.komorebi.media.session.*
import moe.huggy.honorebi.media.session.PlaybackSelection
import com.beeregg2001.komorebi.ui.player.PlaybackBackResult

@Stable
class PlayerPresentationState(
    val session: PlaybackSessionState = PlaybackSessionState(),
) : PlaybackSelection by session {
    val returnState = session.returnState

    // Player overlays
    var isPlayerMiniListOpen by mutableStateOf(false)
    var playerShowOverlay by mutableStateOf(true)
    var playerIsManualOverlay by mutableStateOf(false)
    var playerIsPinnedOverlay by mutableStateOf(false)
    var playerIsSubMenuOpen by mutableStateOf(false)
    var showPlayerControls by mutableStateOf(true)
    var isPlayerSubMenuOpen by mutableStateOf(false)
    var isPlayerSceneSearchOpen by mutableStateOf(false)
    var isMiniPlayerMode by mutableStateOf(false)

    fun enterLive(
        channel: Channel,
        exitMiniPlayer: Boolean = true,
    ) {
        session.enterLive(channel)
        returnState.isReturningFromPlayer = false
        if (exitMiniPlayer) isMiniPlayerMode = false
    }

    fun enterRecorded(program: RecordedProgram, initialPositionMs: Long = 0L) {
        session.enterRecorded(program, initialPositionMs)
        showPlayerControls = true
        exitMiniPlayer()
    }

    fun enterLocalFile(recording: moe.huggy.honorebi.media.local.LocalRecording, initialPositionMs: Long = 0L) {
        dismissPlayerOverlaysForRemoteControl()
        session.enterLocalFile(recording, initialPositionMs)
        showPlayerControls = true
        exitMiniPlayer()
    }

    fun enterSmb(item: SmbItem, initialPositionMs: Long = 0L, saveHistory: Boolean = true) {
        session.enterSmb(item, initialPositionMs, saveHistory)
        showPlayerControls = true
        exitMiniPlayer()
    }

    fun enterJellyfin(
        item: JellyfinVodItem,
        episodes: List<JellyfinVodItem> = emptyList(),
        initialPositionMs: Long = item.playbackPositionMs,
    ) {
        session.enterJellyfin(item, episodes, initialPositionMs)
        showPlayerControls = true
        exitMiniPlayer()
    }

    fun enterJellyfinAudio(
        tracks: List<JellyfinVodItem>,
        startIndex: Int = 0,
        shuffle: Boolean = false,
        repeatMode: AudioRepeatMode = AudioRepeatMode.OFF,
        origin: JellyfinAudioOrigin = JellyfinAudioOrigin.LIBRARY_TRACKS,
        initialPositionMs: Long = 0L,
        restoredShuffled: Boolean = false,
        restoredOriginal: List<JellyfinVodItem>? = null,
        reuseAudioPlayer: Boolean = false,
    ) {
        if (tracks.isEmpty()) return
        session.enterJellyfinAudio(tracks, startIndex, shuffle, repeatMode, origin, initialPositionMs, restoredShuffled, restoredOriginal, reuseAudioPlayer)
        showPlayerControls = true
        exitMiniPlayer()
    }

    fun commitRecordedSwitch(token: RecordedPlaybackToken): Boolean {
        if (!session.commitRecordedSwitch(token)) return false
        showPlayerControls = true
        returnState.isReturningFromPlayer = false
        return true
    }

    fun enterMiniPlayer(): Boolean {
        if (!isPlaybackActive) return false
        isMiniPlayerMode = true
        returnState.isReturningFromPlayer = true
        return true
    }

    fun exitMiniPlayer() {
        isMiniPlayerMode = false
        returnState.isReturningFromPlayer = false
    }

    /** One ordered back action for every playback surface. */
    fun handleBack(): PlaybackBackResult {
        if (!isPlaybackActive) return PlaybackBackResult.Ignored
        when {
            isMiniPlayerMode -> {
                exitMiniPlayer()
                return PlaybackBackResult.RestoredFullscreen
            }
            isPlayerMiniListOpen -> isPlayerMiniListOpen = false
            playerIsSubMenuOpen -> playerIsSubMenuOpen = false
            livePlayback != null && (playerShowOverlay || playerIsPinnedOverlay) -> {
                playerShowOverlay = false
                playerIsManualOverlay = false
                playerIsPinnedOverlay = false
            }
            isPlayerSubMenuOpen -> isPlayerSubMenuOpen = false
            isPlayerSceneSearchOpen -> {
                isPlayerSceneSearchOpen = false
                showPlayerControls = false
            }
            showPlayerControls && (recordedPlayback != null || smbPlayback != null ||
                playbackTarget is PlaybackTarget.LocalFile || jellyfinPlayback != null) ->
                showPlayerControls = false
            else -> leavePlayback()
        }
        return PlaybackBackResult.Handled
    }

    fun leavePlayback(returningFromPlayer: Boolean = true) {
        android.util.Log.i(
            "PlayerPresentationState",
            "leavePlayback(returningFromPlayer=$returningFromPlayer) target=${playbackTarget::class.simpleName}",
        )
        session.endPlaybackSession()
        isMiniPlayerMode = false
        showPlayerControls = true
        returnState.isReturningFromPlayer = returningFromPlayer
    }

    /**
     * リモコン操作で再生が動いたとき、テレビ画面に残っているメニュー類を畳む。
     *
     * 閉じる対象は、自分では引っ込まない (= テレビの前での操作でしか閉じられない) ものだけに絞っている。
     * ライブ視聴の情報オーバーレイはサブメニューさえ閉じれば自前のタイマーで消えるので、ここでは触らない。
     */
    fun dismissPlayerOverlaysForRemoteControl() {
        isPlayerMiniListOpen = false
        playerIsSubMenuOpen = false
        isPlayerSubMenuOpen = false
        isPlayerSceneSearchOpen = false
        showPlayerControls = false
    }

    fun resetPlayback(returningFromPlayer: Boolean = false) {
        android.util.Log.i(
            "PlayerPresentationState",
            "resetPlayback(returningFromPlayer=$returningFromPlayer) target=${playbackTarget::class.simpleName}",
        )
        session.endPlaybackSession()
        session.initialPlaybackPositionMs = 0L
        isMiniPlayerMode = false
        isPlayerMiniListOpen = false
        playerShowOverlay = false
        playerIsManualOverlay = false
        playerIsPinnedOverlay = false
        playerIsSubMenuOpen = false
        isPlayerSubMenuOpen = false
        isPlayerSceneSearchOpen = false
        showPlayerControls = true
        returnState.isReturningFromPlayer = returningFromPlayer
    }
}
