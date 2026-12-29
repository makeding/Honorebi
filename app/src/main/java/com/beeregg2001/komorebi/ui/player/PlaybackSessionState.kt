package com.beeregg2001.komorebi.ui.player

import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinVodItem
import com.beeregg2001.komorebi.data.model.Channel
import com.beeregg2001.komorebi.data.model.RecordedProgram
import com.beeregg2001.komorebi.data.remote.HonomiRemoteCommand
import com.beeregg2001.komorebi.ui.video.smb.SmbItem

/**
 * The single source of truth for the active player. Keeping the payload with
 * its kind makes an impossible combination such as live + SMB unrepresentable.
 */
enum class AudioRepeatMode {
    OFF,
    ALL,
    ONE,
}

enum class JellyfinAudioOrigin {
    LIBRARY_RECENT,
    LIBRARY_ALBUM,
    LIBRARY_ARTIST,
    LIBRARY_TRACKS,
    LIBRARY_PLAYLIST,
    HOME_RECENT_AUDIO,
    VIDEO_TAB;

    companion object {
        fun fromString(raw: String): JellyfinAudioOrigin =
            entries.firstOrNull { it.name.equals(raw.trim(), ignoreCase = true) }
                ?: LIBRARY_TRACKS
    }
}

sealed interface PlaybackTarget {
    data object None : PlaybackTarget
    data class Live(val channel: Channel) : PlaybackTarget
    data class Recorded(val program: RecordedProgram) : PlaybackTarget
    data class Smb(val item: SmbItem, val saveHistory: Boolean = true) : PlaybackTarget
    data class Jellyfin(
        val item: JellyfinVodItem,
        val episodes: List<JellyfinVodItem> = emptyList(),
    ) : PlaybackTarget
    data class JellyfinAudio(
        val queue: List<JellyfinVodItem>,
        val currentIndex: Int = 0,
        val isShuffled: Boolean = false,
        val repeatMode: AudioRepeatMode = AudioRepeatMode.OFF,
        val origin: JellyfinAudioOrigin = JellyfinAudioOrigin.LIBRARY_TRACKS,
        val unshuffledQueue: List<JellyfinVodItem> = queue,
    ) : PlaybackTarget {
        val currentTrack: JellyfinVodItem?
            get() = queue.getOrNull(currentIndex.coerceIn(0, (queue.size - 1).coerceAtLeast(0)))
                .takeIf { queue.isNotEmpty() }
    }
}

/**
 * The lifecycle of a playback session.  The target remains available while it
 * is prepared or switched so the root host never has to briefly render an
 * empty player between two episodes.
 */
sealed interface PlaybackPhase {
    data object Idle : PlaybackPhase
    data class Preparing(val target: PlaybackTarget) : PlaybackPhase
    data class Playing(val target: PlaybackTarget) : PlaybackPhase
    data class Switching(
        val from: PlaybackTarget.Recorded,
        val to: PlaybackTarget.Recorded,
        val reason: PlaybackSwitchReason,
        val initialPositionMs: Long,
        val token: RecordedPlaybackToken,
    ) : PlaybackPhase
}

/** Why a recorded-program session is changing its item without being torn down. */
enum class PlaybackSwitchReason {
    NextEpisode,
    PreviousEpisode,
    QuickSelect,
    RemoteOpen,
}

/** Stable identity of a root-owned playback session (and its Cast lease). */
data class PlaybackSession(val epoch: Long)

/** Identifies one concrete A -> B attempt inside a root playback session. */
data class RecordedPlaybackToken(
    val sessionEpoch: Long,
    val attemptId: Long,
    val programId: Int,
)

/** Identifies a latest-wins remote playback open request. */
data class PlaybackOpenIntentToken(val id: Long)

/**
 * HonomiTV のリモコンから届いたコマンドが「視聴者はテレビの前で操作していない」ことを意味するか。
 *
 * true を返すコマンドでは、テレビ画面に出したままのメニュー類を閉じる。
 * 再生終了後のおすすめメニュー (isPlayerSubMenuOpen) は自動では引っ込まない作りなので、
 * これを閉じないと Web UI から再生を再開しても本編がメニューに隠れたままになる。
 *
 * 音量と CM スキップ設定は再生そのものを動かさず、テレビ側でメニューを見ている最中に
 * 手元で音量だけ変えることもあるため、対象から外している。
 */
internal fun shouldDismissPlayerOverlaysForRemoteCommand(command: HonomiRemoteCommand): Boolean = when (command) {
    is HonomiRemoteCommand.OpenLive,
    is HonomiRemoteCommand.SelectSource,
    is HonomiRemoteCommand.OpenRecording,
    HonomiRemoteCommand.Play,
    HonomiRemoteCommand.Pause,
    HonomiRemoteCommand.Stop,
    is HonomiRemoteCommand.SeekRelative,
    is HonomiRemoteCommand.SeekTo,
    is HonomiRemoteCommand.SkipChapter,
    HonomiRemoteCommand.SkipCM -> true
    HonomiRemoteCommand.VolumeUp,
    HonomiRemoteCommand.VolumeDown,
    HonomiRemoteCommand.VolumeMute,
    is HonomiRemoteCommand.SetVolume,
    is HonomiRemoteCommand.SetCMSkipMode,
    is HonomiRemoteCommand.EnableTemporaryNHKHide,
    HonomiRemoteCommand.CycleAudioTrack,
    HonomiRemoteCommand.ToggleSubtitle,
    HonomiRemoteCommand.CycleSubtitleLanguage,
    is HonomiRemoteCommand.SetPlaybackSpeed,
    HonomiRemoteCommand.CyclePlaybackSpeed,
    HonomiRemoteCommand.NextTrack,
    HonomiRemoteCommand.PreviousTrack,
    HonomiRemoteCommand.ToggleKaraoke,
    HonomiRemoteCommand.ToggleLCrop,
    HonomiRemoteCommand.TakeCapture,
    HonomiRemoteCommand.ToggleComment,
    HonomiRemoteCommand.ToggleScreenOff,
    is HonomiRemoteCommand.SetSleepTimer,
    is HonomiRemoteCommand.DataBroadcastKey -> false
}

enum class PlaybackBackResult { Ignored, Handled, RestoredFullscreen }

/**
 * State and transitions that belong to playback, rather than to the launcher.
 *
 * Navigation sends requests directly to this holder; player surfaces own its controls.
 */
@Stable
class PlaybackSessionState {
    var playbackTarget by mutableStateOf<PlaybackTarget>(PlaybackTarget.None)
        private set
    var playbackPhase by mutableStateOf<PlaybackPhase>(PlaybackPhase.Idle)
        private set
    var playbackSession by mutableStateOf<PlaybackSession?>(null)
        private set
    val playbackSessionEpoch: Long? get() = playbackSession?.epoch
    var initialPlaybackPositionMs by mutableLongStateOf(0L)

    private var nextPlaybackSessionEpoch = 0L
    private var nextRecordedPlaybackAttemptId = 0L
    private var switchRollbackPositionMs = 0L
    @Volatile private var activeRecordedPlaybackToken: RecordedPlaybackToken? = null
    @Volatile private var currentPlaybackOpenIntent: PlaybackOpenIntentToken? = null
    private var nextPlaybackOpenIntentId = 0L
    private var beforePlayerRemoval: ((PlaybackTarget) -> Unit)? = null

    /** Runs while the old Surface is still attached, before navigation removes its host. */
    internal fun registerBeforePlayerRemoval(action: (PlaybackTarget) -> Unit): () -> Unit {
        beforePlayerRemoval = action
        return { if (beforePlayerRemoval === action) beforePlayerRemoval = null }
    }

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

    // Playback return and restoration state
    var lastSelectedChannelId by mutableStateOf<String?>(null)
    var lastSelectedProgramId by mutableStateOf<String?>(null)
    var isReturningFromPlayer by mutableStateOf(false)
    var lastPlayedRecordingId by mutableStateOf<Int?>(null)
    var lastPlayedSmbPath by mutableStateOf<String?>(null)
    var smbLaunchSerial by mutableLongStateOf(0L)
        private set
    var lastPlayedJellyfinItemId by mutableStateOf<String?>(null)
    var jellyfinLaunchSerial by mutableLongStateOf(0L)
        private set
    var jellyfinAudioLaunchSerial by mutableLongStateOf(0L)
        private set
    var jellyfinAudioReloadSerial by mutableLongStateOf(0L)
        private set

    val isPlaybackActive: Boolean get() = playbackPhase !is PlaybackPhase.Idle
    /**
     * The item a player host should materialize. During a handoff this is the
     * incoming recording, while [playbackTarget] remains the committed item
     * until that player is ready to commit.
     */
    val renderPlaybackTarget: PlaybackTarget
        get() = when (val phase = playbackPhase) {
            is PlaybackPhase.Preparing -> phase.target
            is PlaybackPhase.Playing -> phase.target
            is PlaybackPhase.Switching -> phase.to
            PlaybackPhase.Idle -> PlaybackTarget.None
        }
    val renderInitialPlaybackPositionMs: Long
        get() = (playbackPhase as? PlaybackPhase.Switching)?.initialPositionMs
            ?: initialPlaybackPositionMs
    val recordedPlaybackToken: RecordedPlaybackToken
        get() = requireNotNull(activeRecordedPlaybackToken) { "Recorded playback must have a token" }
    val livePlayback: PlaybackTarget.Live? get() = playbackTarget as? PlaybackTarget.Live
    val recordedPlayback: PlaybackTarget.Recorded? get() = playbackTarget as? PlaybackTarget.Recorded
    val smbPlayback: PlaybackTarget.Smb? get() = playbackTarget as? PlaybackTarget.Smb
    val jellyfinPlayback: PlaybackTarget.Jellyfin? get() = playbackTarget as? PlaybackTarget.Jellyfin
    val jellyfinAudioPlayback: PlaybackTarget.JellyfinAudio? get() = playbackTarget as? PlaybackTarget.JellyfinAudio

    fun enterLive(
        channel: Channel,
        exitMiniPlayer: Boolean = true,
    ) {
        invalidatePlaybackOpenIntents()
        startPlayback(PlaybackTarget.Live(channel), 0L)
        lastSelectedChannelId = channel.id
        lastSelectedProgramId = null
        isReturningFromPlayer = false
        if (exitMiniPlayer) isMiniPlayerMode = false
    }

    fun enterRecorded(program: RecordedProgram, initialPositionMs: Long = 0L) {
        invalidatePlaybackOpenIntents()
        startPlayback(PlaybackTarget.Recorded(program), initialPositionMs)
        lastSelectedProgramId = program.id.toString()
        lastSelectedChannelId = null
        lastPlayedRecordingId = program.id
        showPlayerControls = true
        isReturningFromPlayer = false
        isMiniPlayerMode = false
    }

    fun enterSmb(item: SmbItem, initialPositionMs: Long = 0L, saveHistory: Boolean = true) {
        invalidatePlaybackOpenIntents()
        smbLaunchSerial += 1L
        startPlayback(PlaybackTarget.Smb(item, saveHistory = saveHistory), initialPositionMs)
        lastPlayedSmbPath = item.path
        showPlayerControls = true
        isReturningFromPlayer = false
        isMiniPlayerMode = false
    }

    fun enterJellyfin(
        item: JellyfinVodItem,
        episodes: List<JellyfinVodItem> = emptyList(),
        initialPositionMs: Long = item.playbackPositionMs,
    ) {
        invalidatePlaybackOpenIntents()
        jellyfinLaunchSerial += 1L
        startPlayback(PlaybackTarget.Jellyfin(item = item, episodes = episodes), initialPositionMs)
        lastSelectedProgramId = item.id
        lastSelectedChannelId = null
        lastPlayedJellyfinItemId = item.id
        showPlayerControls = true
        isReturningFromPlayer = false
        isMiniPlayerMode = false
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
        invalidatePlaybackOpenIntents()
        if (reuseAudioPlayer && jellyfinAudioPlayback != null) {
            jellyfinAudioReloadSerial += 1L
        } else {
            jellyfinAudioLaunchSerial += 1L
        }
        val safeStartIndex = startIndex.coerceIn(0, tracks.lastIndex)
        val unshuffled = tracks.toList()
        val (queue, effectiveIndex) = if (shuffle && unshuffled.size > 1) {
            val pinned = unshuffled[safeStartIndex]
            val remaining = unshuffled.toMutableList().apply { removeAt(safeStartIndex) }
            remaining.shuffle()
            (listOf(pinned) + remaining) to 0
        } else {
            unshuffled to safeStartIndex
        }
        val track = queue[effectiveIndex]
        startPlayback(
            PlaybackTarget.JellyfinAudio(
                queue = queue,
                currentIndex = effectiveIndex,
                isShuffled = shuffle || restoredShuffled,
                repeatMode = repeatMode,
                origin = origin,
                unshuffledQueue = restoredOriginal ?: unshuffled,
            ),
            initialPositionMs.coerceAtLeast(0L),
        )
        lastSelectedProgramId = track.id
        lastSelectedChannelId = null
        lastPlayedJellyfinItemId = track.id
        showPlayerControls = true
        isReturningFromPlayer = false
        isMiniPlayerMode = false
    }

    fun enqueueJellyfin(items: List<JellyfinVodItem>, next: Boolean): Boolean {
        if (items.isEmpty()) return false
        val target = when (val current = playbackTarget) {
            is PlaybackTarget.JellyfinAudio -> {
                if (items.any { !it.isAudio }) return false
                val queue = current.queue.toMutableList()
                queue.addAll(if (next) current.currentIndex + 1 else queue.size, items)
                val original = current.unshuffledQueue.toMutableList()
                val originalIndex = original.indexOfFirst { it.id == current.currentTrack?.id }
                original.addAll(if (next && originalIndex >= 0) originalIndex + 1 else original.size, items)
                current.copy(queue = queue, unshuffledQueue = original)
            }
            is PlaybackTarget.Jellyfin -> {
                if (items.any { it.isAudio }) return false
                val episodes = current.episodes.ifEmpty { listOf(current.item) }.toMutableList()
                val index = episodes.indexOfFirst { it.id == lastPlayedJellyfinItemId }
                episodes.addAll(if (next && index >= 0) index + 1 else episodes.size, items)
                current.copy(episodes = episodes)
            }
            else -> return false
        }
        playbackTarget = target
        playbackPhase = PlaybackPhase.Playing(target)
        return true
    }

    /**
     * Switches the active track within the current [PlaybackTarget.JellyfinAudio] queue
     * without incrementing [jellyfinAudioLaunchSerial], replacing [playbackSession], or
     * firing [beforePlayerRemoval], so ExoPlayer / MediaSession / ForegroundService stay alive.
     */
    fun switchAudioTrack(
        index: Int,
        initialPositionMs: Long = 0L,
    ): Boolean {
        val current = playbackTarget as? PlaybackTarget.JellyfinAudio ?: return false
        if (index !in current.queue.indices) return false
        val track = current.queue[index]
        val next = current.copy(currentIndex = index)
        val clampedPosition = initialPositionMs.coerceAtLeast(0L)
        playbackTarget = next
        this.initialPlaybackPositionMs = clampedPosition
        playbackPhase = PlaybackPhase.Playing(next)
        lastSelectedProgramId = track.id
        lastSelectedChannelId = null
        lastPlayedJellyfinItemId = track.id
        return true
    }

    fun switchAudioVariant(item: JellyfinVodItem, positionMs: Long): Boolean {
        val current = playbackTarget as? PlaybackTarget.JellyfinAudio ?: return false
        val previous = current.currentTrack ?: return false
        val queue = current.queue.toMutableList().apply { this[current.currentIndex] = item }
        val original = current.unshuffledQueue.toMutableList()
        val originalIndex = original.indexOfFirst { it.id == previous.id }
        if (originalIndex >= 0) original[originalIndex] = item
        val next = current.copy(queue = queue, unshuffledQueue = original)
        playbackTarget = next
        initialPlaybackPositionMs = positionMs.coerceAtLeast(0L)
        playbackPhase = PlaybackPhase.Playing(next)
        lastSelectedProgramId = item.id
        lastPlayedJellyfinItemId = item.id
        return true
    }

    fun nextAudioTrack(manual: Boolean = true): Boolean {
        val current = playbackTarget as? PlaybackTarget.JellyfinAudio ?: return false
        if (current.queue.isEmpty()) return false
        val nextIndex = when {
            current.currentIndex + 1 < current.queue.size -> current.currentIndex + 1
            current.repeatMode == AudioRepeatMode.ALL -> 0
            manual && current.repeatMode == AudioRepeatMode.ONE && current.queue.size > 1 -> 0
            else -> return false
        }
        return switchAudioTrack(nextIndex, initialPositionMs = 0L)
    }

    fun previousAudioTrack(): Boolean {
        val current = playbackTarget as? PlaybackTarget.JellyfinAudio ?: return false
        if (current.queue.isEmpty()) return false
        val prevIndex = when {
            current.currentIndex - 1 >= 0 -> current.currentIndex - 1
            current.repeatMode == AudioRepeatMode.ALL -> current.queue.lastIndex
            else -> return false
        }
        return switchAudioTrack(prevIndex, initialPositionMs = 0L)
    }

    fun toggleAudioShuffle(): Boolean {
        val current = playbackTarget as? PlaybackTarget.JellyfinAudio ?: return false
        val activeTrack = current.currentTrack ?: return false
        val nextTarget = if (!current.isShuffled) {
            val remaining = current.queue.toMutableList().apply {
                if (current.currentIndex in indices) removeAt(current.currentIndex)
            }
            remaining.shuffle()
            current.copy(
                queue = listOf(activeTrack) + remaining,
                currentIndex = 0,
                isShuffled = true,
            )
        } else {
            val restoredQueue = current.unshuffledQueue.ifEmpty { current.queue }
            val restoredIndex = restoredQueue.indexOfFirst { it.id == activeTrack.id }.coerceAtLeast(0)
            current.copy(
                queue = restoredQueue,
                currentIndex = restoredIndex,
                isShuffled = false,
            )
        }
        playbackTarget = nextTarget
        playbackPhase = PlaybackPhase.Playing(nextTarget)
        return true
    }

    fun shuffleAudioAndPlayNext(): Boolean {
        val current = playbackTarget as? PlaybackTarget.JellyfinAudio ?: return false
        val activeTrack = current.currentTrack ?: return false
        if (current.queue.size < 2) return false
        val remaining = current.queue.toMutableList().apply { removeAt(current.currentIndex) }
        remaining.shuffle()
        playbackTarget = current.copy(queue = listOf(activeTrack) + remaining, currentIndex = 0, isShuffled = true)
        return switchAudioTrack(1)
    }

    fun cycleAudioRepeatMode(): AudioRepeatMode? {
        val current = playbackTarget as? PlaybackTarget.JellyfinAudio ?: return null
        val nextMode = when (current.repeatMode) {
            AudioRepeatMode.OFF -> AudioRepeatMode.ALL
            AudioRepeatMode.ALL -> AudioRepeatMode.ONE
            AudioRepeatMode.ONE -> AudioRepeatMode.OFF
        }
        val nextTarget = current.copy(repeatMode = nextMode)
        playbackTarget = nextTarget
        playbackPhase = PlaybackPhase.Playing(nextTarget)
        return nextMode
    }

    fun enterMiniPlayer(): Boolean {
        if (!isPlaybackActive) return false
        isMiniPlayerMode = true
        isReturningFromPlayer = true
        return true
    }

    fun exitMiniPlayer() {
        isMiniPlayerMode = false
        isReturningFromPlayer = false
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
            showPlayerControls && (recordedPlayback != null || smbPlayback != null || jellyfinPlayback != null) ->
                showPlayerControls = false
            else -> leavePlayback()
        }
        return PlaybackBackResult.Handled
    }

    /**
     * Starts a recorded-item handoff inside the current session.  Until
     * [commitRecordedSwitch] succeeds, [playbackTarget] stays on [from], which
     * keeps the root player and its Cast route continuously owned.
     */
    fun beginRecordedSwitch(
        program: RecordedProgram,
        initialPositionMs: Long = 0L,
        reason: PlaybackSwitchReason,
    ): Boolean {
        invalidatePlaybackOpenIntents()
        val from = playbackTarget as? PlaybackTarget.Recorded ?: return false
        if (playbackPhase !is PlaybackPhase.Playing && playbackPhase !is PlaybackPhase.Switching) return false
        if (playbackSession == null) return false
        if (from.program.id == program.id && reason != PlaybackSwitchReason.RemoteOpen) return false

        if (playbackPhase !is PlaybackPhase.Switching) switchRollbackPositionMs = this.initialPlaybackPositionMs
        val token = newRecordedPlaybackToken(program.id)
        activeRecordedPlaybackToken = token
        playbackPhase = PlaybackPhase.Switching(
            from = from,
            to = PlaybackTarget.Recorded(program),
            reason = reason,
            initialPositionMs = initialPositionMs.coerceAtLeast(0L),
            token = token,
        )
        return true
    }

    /** Applies a successful recorded-item handoff without replacing the playback session. */
    fun commitRecordedSwitch(token: RecordedPlaybackToken): Boolean {
        val transition = playbackPhase as? PlaybackPhase.Switching ?: return false
        if (transition.token != token) return false
        playbackTarget = transition.to
        initialPlaybackPositionMs = transition.initialPositionMs
        lastSelectedProgramId = transition.to.program.id.toString()
        lastSelectedChannelId = null
        lastPlayedRecordingId = transition.to.program.id
        showPlayerControls = true
        isReturningFromPlayer = false
        playbackPhase = PlaybackPhase.Playing(transition.to)
        return true
    }

    /** Restores the previously playing recording when its replacement cannot be prepared. */
    fun failRecordedSwitch(token: RecordedPlaybackToken): Boolean {
        val transition = playbackPhase as? PlaybackPhase.Switching ?: return false
        if (transition.token != token) return false
        activeRecordedPlaybackToken = newRecordedPlaybackToken(transition.from.program.id)
        playbackTarget = transition.from
        initialPlaybackPositionMs = switchRollbackPositionMs
        playbackPhase = PlaybackPhase.Playing(transition.from)
        return true
    }

    fun leavePlayback(returningFromPlayer: Boolean = true) {
        android.util.Log.i(
            "PlaybackSessionState",
            "leavePlayback(returningFromPlayer=$returningFromPlayer) target=${playbackTarget::class.simpleName}",
        )
        invalidatePlaybackOpenIntents()
        endPlaybackSession()
        isMiniPlayerMode = false
        showPlayerControls = true
        isReturningFromPlayer = returningFromPlayer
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
            "PlaybackSessionState",
            "resetPlayback(returningFromPlayer=$returningFromPlayer) target=${playbackTarget::class.simpleName}",
        )
        invalidatePlaybackOpenIntents()
        endPlaybackSession()
        initialPlaybackPositionMs = 0L
        isMiniPlayerMode = false
        isPlayerMiniListOpen = false
        playerShowOverlay = false
        playerIsManualOverlay = false
        playerIsPinnedOverlay = false
        playerIsSubMenuOpen = false
        isPlayerSubMenuOpen = false
        isPlayerSceneSearchOpen = false
        showPlayerControls = true
        isReturningFromPlayer = returningFromPlayer
    }

    /** The token fence is always published before UI state exposes its target. */
    private fun startPlayback(target: PlaybackTarget, initialPositionMs: Long = 0L) {
        val previous = renderPlaybackTarget
        if (previous != PlaybackTarget.None && previous::class != target::class) {
            beforePlayerRemoval?.invoke(previous)
        }
        if (playbackSession == null) {
            playbackSession = PlaybackSession(epoch = ++nextPlaybackSessionEpoch)
        }
        activeRecordedPlaybackToken = (target as? PlaybackTarget.Recorded)
            ?.let { newRecordedPlaybackToken(it.program.id) }
        playbackTarget = target
        this.initialPlaybackPositionMs = initialPositionMs
        playbackPhase = PlaybackPhase.Playing(target)
    }

    @Synchronized
    fun beginPlaybackOpenIntent(): PlaybackOpenIntentToken {
        return PlaybackOpenIntentToken(++nextPlaybackOpenIntentId).also { currentPlaybackOpenIntent = it }
    }

    @Synchronized
    fun completePlaybackOpenIntent(token: PlaybackOpenIntentToken): Boolean {
        if (currentPlaybackOpenIntent != token) return false
        currentPlaybackOpenIntent = null
        return true
    }

    fun failPlaybackOpenIntent(token: PlaybackOpenIntentToken): Boolean = completePlaybackOpenIntent(token)

    fun isCurrentPlaybackOpenIntent(token: PlaybackOpenIntentToken): Boolean = currentPlaybackOpenIntent == token

    fun isCurrentRecordedPlayback(token: RecordedPlaybackToken): Boolean {
        return activeRecordedPlaybackToken == token
    }

    @Synchronized
    fun invalidatePlaybackOpenIntents() {
        currentPlaybackOpenIntent = null
    }

    private fun newRecordedPlaybackToken(programId: Int): RecordedPlaybackToken = RecordedPlaybackToken(
        sessionEpoch = requireNotNull(playbackSession).epoch,
        attemptId = ++nextRecordedPlaybackAttemptId,
        programId = programId,
    )

    private fun endPlaybackSession() {
        activeRecordedPlaybackToken = null
        if (renderPlaybackTarget != PlaybackTarget.None) {
            beforePlayerRemoval?.invoke(renderPlaybackTarget)
        }
        playbackTarget = PlaybackTarget.None
        playbackPhase = PlaybackPhase.Idle
        playbackSession = null
        switchRollbackPositionMs = 0L
    }
}
