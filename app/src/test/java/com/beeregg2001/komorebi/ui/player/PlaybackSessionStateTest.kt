package com.beeregg2001.komorebi.ui.player

import com.beeregg2001.komorebi.media.session.AudioRepeatMode
import com.beeregg2001.komorebi.media.session.JellyfinAudioOrigin
import com.beeregg2001.komorebi.media.session.PlaybackPhase
import com.beeregg2001.komorebi.media.session.PlaybackSwitchReason
import com.beeregg2001.komorebi.media.session.PlaybackTarget
import moe.huggy.honorebi.ui.player.PlayerPresentationState

import com.beeregg2001.komorebi.ui.player.*

import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinVodItem
import com.beeregg2001.komorebi.data.remote.HonomiRemoteCommand
import com.beeregg2001.komorebi.data.remote.HonomiRemoteSkipDirection
import com.beeregg2001.komorebi.data.model.CmSkipMode
import com.beeregg2001.komorebi.data.model.Channel
import com.beeregg2001.komorebi.data.model.RecordedProgram
import com.beeregg2001.komorebi.data.model.RecordedVideo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PlaybackSessionStateTest {

    @Test fun leavingReleasesThePlayerBeforeItsTargetAndHostDisappear() {
        val state = PlayerPresentationState()
        state.enterLive(channel())
        val previous = state.session.renderPlaybackTarget
        val released = mutableListOf<PlaybackTarget>()
        state.session.controller.registerBeforePlayerRemoval {
            assertTrue(state.isPlaybackActive)
            assertEquals(previous, state.session.renderPlaybackTarget)
            released += it
        }
        state.playerShowOverlay = false
        state.handleBack()
        assertEquals(listOf(previous), released)
        assertEquals(PlaybackTarget.None, state.session.renderPlaybackTarget)
        state.leavePlayback()
        assertEquals(1, released.size)
    }

    @Test fun chromeMiniAndLiveSwitchKeepThePlayerButChangingSourceReleasesIt() {
        val state = PlayerPresentationState()
        state.enterLive(channel())
        val released = mutableListOf<PlaybackTarget>()
        state.session.controller.registerBeforePlayerRemoval { released += it }
        state.enterMiniPlayer()
        state.handleBack()
        state.handleBack() // Hide the information overlay.
        state.enterLive(channel())
        assertTrue(released.isEmpty())
        val previous = state.session.renderPlaybackTarget
        state.enterRecorded(recording())
        assertEquals(listOf(previous), released)
        assertTrue(state.session.renderPlaybackTarget is PlaybackTarget.Recorded)
    }

    @Test fun switchingFromJellyfinToLiveOrRecordedReleasesJellyfinBeforeTargetChanges() {
        val state = PlayerPresentationState()
        val jellyfinVideo = JellyfinVodItem(
            id = "jf-video-1",
            name = "Episode 1",
            type = "Episode",
            runTimeTicks = 1_440_000L * JellyfinVodItem.TICKS_PER_MS,
        )
        val released = mutableListOf<PlaybackTarget>()
        fun mountJellyfin(): () -> Unit {
            state.enterJellyfin(jellyfinVideo)
            return state.session.controller.registerBeforePlayerRemoval { previous ->
                assertTrue(state.session.renderPlaybackTarget is PlaybackTarget.Jellyfin)
                assertEquals(state.session.renderPlaybackTarget, previous)
                released += previous
            }
        }

        val disposeFirst = mountJellyfin()
        state.enterLive(channel())
        disposeFirst()
        assertEquals(1, released.size)
        assertTrue(released.single() is PlaybackTarget.Jellyfin)
        assertTrue(state.session.renderPlaybackTarget is PlaybackTarget.Live)

        val disposeSecond = mountJellyfin()
        state.enterRecorded(recording())
        disposeSecond()
        assertEquals(2, released.size)
        assertTrue(released.last() is PlaybackTarget.Jellyfin)
        assertTrue(state.session.renderPlaybackTarget is PlaybackTarget.Recorded)
    }

    @Test fun resetReleasesBeforeRemovalAndAnOldHostCannotUnregisterTheCurrentHost() {
        val state = PlayerPresentationState()
        state.enterLive(channel())
        val unregisterOld = state.session.controller.registerBeforePlayerRemoval { error("Old host") }
        var releases = 0
        val unregisterCurrent = state.session.controller.registerBeforePlayerRemoval {
            assertTrue(state.session.renderPlaybackTarget is PlaybackTarget.Live)
            releases++
        }
        unregisterOld()
        state.resetPlayback()
        assertEquals(1, releases)
        unregisterCurrent()
        state.enterLive(channel())
        state.leavePlayback()
        assertEquals(1, releases)
    }

    @Test
    fun backClosesOneSurfaceBeforeLeavingPlayback() {
        val state = PlayerPresentationState()
        state.enterLive(channel())
        state.enterMiniPlayer()
        state.isPlayerMiniListOpen = true
        state.playerIsSubMenuOpen = true
        state.playerShowOverlay = true
        assertEquals(PlaybackBackResult.RestoredFullscreen, state.handleBack())
        assertTrue(state.isPlayerMiniListOpen)
        assertEquals(PlaybackBackResult.Handled, state.handleBack())
        assertFalse(state.isPlayerMiniListOpen)
        assertTrue(state.playerIsSubMenuOpen)
        state.handleBack()
        assertFalse(state.playerIsSubMenuOpen)
        assertTrue(state.playerShowOverlay)
        state.handleBack()
        assertFalse(state.playerShowOverlay)
        assertTrue(state.isPlaybackActive)
        state.handleBack()
        assertFalse(state.isPlaybackActive)
        assertEquals(PlaybackBackResult.Ignored, state.handleBack())
    }

    @Test
    fun recordedBackClosesControlsBeforeLeavingPlayback() {
        val state = PlayerPresentationState()
        state.enterRecorded(recording())
        state.showPlayerControls = true
        state.handleBack()
        assertFalse(state.showPlayerControls)
        assertTrue(state.isPlaybackActive)
        state.handleBack()
        assertFalse(state.isPlaybackActive)
    }

    @Test
    fun recordedBackRetiresSearchBeforeEndingSession() {
        val state = PlayerPresentationState()
        state.enterRecorded(recording())
        state.isPlayerSubMenuOpen = true
        state.isPlayerSceneSearchOpen = true
        state.handleBack()
        assertFalse(state.isPlayerSubMenuOpen)
        assertTrue(state.isPlayerSceneSearchOpen)
        state.handleBack()
        assertFalse(state.isPlayerSceneSearchOpen)
        assertFalse(state.showPlayerControls)
        assertTrue(state.isPlaybackActive)
    }

    @Test
    fun enterTransitions_keepExactlyOneTargetAndUpdateReturnState() {
        val state = PlayerPresentationState()
        val channel = channel()
        val recording = recording()

        state.enterLive(channel)
        assertEquals(PlaybackTarget.Live(channel), state.playbackTarget)
        assertEquals(channel.id, state.returnState.lastSelectedChannelId)

        state.enterRecorded(recording, initialPositionMs = 12_345L)
        assertEquals(PlaybackTarget.Recorded(recording), state.playbackTarget)
        assertEquals(12_345L, state.session.initialPlaybackPositionMs)
        assertEquals(recording.id, state.returnState.lastPlayedRecordingId)
        assertFalse(state.isMiniPlayerMode)
    }

    @Test
    fun enterMiniPlayer_marksReturningFromPlayerAndExitClearsIt() {
        val state = PlayerPresentationState()
        state.enterLive(channel())
        assertFalse(state.returnState.isReturningFromPlayer)

        assertTrue(state.enterMiniPlayer())
        assertTrue(state.isMiniPlayerMode)
        assertTrue(state.returnState.isReturningFromPlayer)

        state.exitMiniPlayer()
        assertFalse(state.isMiniPlayerMode)
        assertFalse(state.returnState.isReturningFromPlayer)
    }

    @Test
    fun resetPlayback_onlyResetsPlaybackOwnedState() {
        val state = PlayerPresentationState()
        state.enterLive(channel())
        state.session.initialPlaybackPositionMs = 7_000L
        state.isMiniPlayerMode = true
        state.isPlayerMiniListOpen = true
        state.playerShowOverlay = true
        state.playerIsManualOverlay = true
        state.playerIsPinnedOverlay = true
        state.playerIsSubMenuOpen = true
        state.isPlayerSubMenuOpen = true
        state.isPlayerSceneSearchOpen = true
        state.showPlayerControls = false
        state.returnState.isReturningFromPlayer = true

        state.resetPlayback()

        assertEquals(PlaybackTarget.None, state.playbackTarget)
        assertEquals(0L, state.session.initialPlaybackPositionMs)
        assertFalse(state.isMiniPlayerMode)
        assertFalse(state.isPlayerMiniListOpen)
        assertFalse(state.playerShowOverlay)
        assertFalse(state.playerIsManualOverlay)
        assertFalse(state.playerIsPinnedOverlay)
        assertFalse(state.playerIsSubMenuOpen)
        assertFalse(state.isPlayerSubMenuOpen)
        assertFalse(state.isPlayerSceneSearchOpen)
        assertTrue(state.showPlayerControls)
        assertFalse(state.returnState.isReturningFromPlayer)
    }

    @Test
    fun recordedSwitch_keepsTheSessionAndNeverClearsTheCurrentTarget() {
        val state = PlayerPresentationState()
        val first = recording(id = 42)
        val next = recording(id = 43)
        state.enterRecorded(first, initialPositionMs = 1_000L)
        val session = requireNotNull(state.session.playbackSession)

        assertTrue(state.session.beginRecordedSwitch(next, initialPositionMs = 2_000L, reason = PlaybackSwitchReason.NextEpisode))

        assertEquals(PlaybackTarget.Recorded(first), state.playbackTarget)
        assertEquals(PlaybackTarget.Recorded(next), state.session.renderPlaybackTarget)
        assertEquals(2_000L, state.session.renderInitialPlaybackPositionMs)
        assertSame(session, state.session.playbackSession)
        assertEquals(
            PlaybackPhase.Switching(
                from = PlaybackTarget.Recorded(first),
                to = PlaybackTarget.Recorded(next),
                reason = PlaybackSwitchReason.NextEpisode,
                initialPositionMs = 2_000L,
                token = state.session.recordedPlaybackToken,
            ),
            state.session.playbackPhase,
        )
        assertTrue(state.commitRecordedSwitch(state.session.recordedPlaybackToken))
        assertEquals(PlaybackTarget.Recorded(next), state.playbackTarget)
        assertEquals(PlaybackPhase.Playing(PlaybackTarget.Recorded(next)), state.session.playbackPhase)
        assertSame(session, state.session.playbackSession)
        assertEquals(2_000L, state.session.initialPlaybackPositionMs)
    }

    @Test
    fun failedRecordedSwitch_restoresThePreviousRecordingAndSession() {
        val state = PlayerPresentationState()
        val first = recording(id = 42)
        state.enterRecorded(first, initialPositionMs = 1_000L)
        val session = requireNotNull(state.session.playbackSession)

        assertTrue(state.session.beginRecordedSwitch(recording(id = 43), initialPositionMs = 2_000L, reason = PlaybackSwitchReason.QuickSelect))
        assertTrue(state.session.failRecordedSwitch(state.session.recordedPlaybackToken))

        assertEquals(PlaybackTarget.Recorded(first), state.playbackTarget)
        assertEquals(PlaybackTarget.Recorded(first), state.session.renderPlaybackTarget)
        assertEquals(1_000L, state.session.renderInitialPlaybackPositionMs)
        assertEquals(PlaybackPhase.Playing(PlaybackTarget.Recorded(first)), state.session.playbackPhase)
        assertEquals(1_000L, state.session.initialPlaybackPositionMs)
        assertSame(session, state.session.playbackSession)
    }

    @Test
    fun recordedSwitch_rejectsTheCurrentProgram() {
        val state = PlayerPresentationState()
        val current = recording(id = 42)
        state.enterRecorded(current)

        assertFalse(
            state.session.beginRecordedSwitch(
                current,
                reason = PlaybackSwitchReason.QuickSelect,
            )
        )
        assertEquals(PlaybackPhase.Playing(PlaybackTarget.Recorded(current)), state.session.playbackPhase)
    }

    @Test
    fun recordedSwitch_ignoresReadyAndFailureFromAnotherAttemptOrSession() {
        val state = PlayerPresentationState()
        val first = recording(id = 42)
        state.enterRecorded(first)
        assertTrue(state.session.beginRecordedSwitch(recording(id = 43), reason = PlaybackSwitchReason.NextEpisode))
        val token = state.session.recordedPlaybackToken
        val staleAttempt = token.copy(attemptId = token.attemptId - 1)
        val staleEpoch = token.copy(sessionEpoch = token.sessionEpoch + 1)

        assertFalse(state.commitRecordedSwitch(staleAttempt))
        assertFalse(state.session.failRecordedSwitch(staleEpoch))
        assertEquals(PlaybackPhase.Switching::class, state.session.playbackPhase::class)
        assertTrue(state.session.failRecordedSwitch(token))
        assertEquals(PlaybackPhase.Playing(PlaybackTarget.Recorded(first)), state.session.playbackPhase)
    }

    @Test
    fun leavePlayback_endsTheSessionAndReturnsToIdle() {
        val state = PlayerPresentationState()
        state.enterRecorded(recording())

        state.leavePlayback()

        assertEquals(PlaybackTarget.None, state.playbackTarget)
        assertEquals(PlaybackPhase.Idle, state.session.playbackPhase)
        assertNull(state.session.playbackSession)
    }

    @Test
    fun recordedSwitch_isLatestWinsAndRejectsSupersededCallbacks() {
        val state = PlayerPresentationState()
        val first = recording(id = 42)
        state.enterRecorded(first)
        val firstToken = state.session.recordedPlaybackToken

        assertTrue(state.session.beginRecordedSwitch(recording(id = 43), reason = PlaybackSwitchReason.NextEpisode))
        val secondToken = state.session.recordedPlaybackToken
        assertTrue(state.session.beginRecordedSwitch(recording(id = 44), reason = PlaybackSwitchReason.QuickSelect))
        val thirdToken = state.session.recordedPlaybackToken

        assertFalse(state.session.isCurrentRecordedPlayback(firstToken))
        assertFalse(state.commitRecordedSwitch(secondToken))
        assertFalse(state.session.failRecordedSwitch(secondToken))
        assertTrue(state.commitRecordedSwitch(thirdToken))
        assertEquals(44, state.recordedPlayback?.program?.id)
    }

    @Test
    fun failedRecordedSwitch_issuesANewTokenForTheRollbackProgram() {
        val state = PlayerPresentationState()
        val first = recording(id = 42)
        state.enterRecorded(first)
        val originalToken = state.session.recordedPlaybackToken
        assertTrue(state.session.beginRecordedSwitch(recording(id = 43), reason = PlaybackSwitchReason.NextEpisode))
        val failedToken = state.session.recordedPlaybackToken

        assertTrue(state.session.failRecordedSwitch(failedToken))

        assertEquals(first.id, state.session.recordedPlaybackToken.programId)
        assertFalse(state.session.isCurrentRecordedPlayback(originalToken))
        assertFalse(state.session.isCurrentRecordedPlayback(failedToken))
    }

    @Test
    fun playbackOpenIntent_crossTypeRequestsAreLatestWinsAndLocalPlaybackInvalidatesIt() {
        val state = PlayerPresentationState()
        val recordingIntent = state.session.beginPlaybackOpenIntent()
        val liveIntent = state.session.beginPlaybackOpenIntent()

        assertFalse(state.session.completePlaybackOpenIntent(recordingIntent))
        assertTrue(state.session.completePlaybackOpenIntent(liveIntent))
        val liveThenRecording = state.session.beginPlaybackOpenIntent()
        state.session.beginPlaybackOpenIntent()
        assertFalse(state.session.completePlaybackOpenIntent(liveThenRecording))

        val pending = state.session.beginPlaybackOpenIntent()
        state.enterLive(channel())
        assertFalse(state.session.completePlaybackOpenIntent(pending))
    }

    @Test
    fun playbackSession_livesUntilLeaveEvenWhenOrdinaryEnterChangesTarget() {
        val state = PlayerPresentationState()
        state.enterLive(channel())
        val firstSession = requireNotNull(state.session.playbackSession)

        state.enterLive(channel(id = "gr-next"))

        assertSame(firstSession, state.session.playbackSession)
        assertEquals(PlaybackTarget.Live(channel(id = "gr-next")), state.playbackTarget)

        state.leavePlayback()
        state.enterLive(channel(id = "gr-after-leave"))

        val secondSession = requireNotNull(state.session.playbackSession)
        assertFalse(firstSession == secondSession)
        assertTrue(secondSession.epoch > firstSession.epoch)
        assertEquals(PlaybackPhase.Playing(PlaybackTarget.Live(channel(id = "gr-after-leave"))), state.session.playbackPhase)
    }

    /**
     * 再生終了後のおすすめメニューは自動では引っ込まないため、
     * リモコンから再生を動かしたときに閉じられないと本編がメニューに隠れたままになる。
     */
    @Test
    fun remoteControlPlaybackDismissesStickyPlayerOverlays() {
        val state = PlayerPresentationState()
        state.enterLive(channel())
        state.isPlayerMiniListOpen = true
        state.playerIsSubMenuOpen = true
        state.isPlayerSubMenuOpen = true
        state.isPlayerSceneSearchOpen = true
        state.showPlayerControls = true

        state.dismissPlayerOverlaysForRemoteControl()

        assertFalse(state.isPlayerMiniListOpen)
        assertFalse(state.playerIsSubMenuOpen)
        assertFalse(state.isPlayerSubMenuOpen)
        assertFalse(state.isPlayerSceneSearchOpen)
        assertFalse(state.showPlayerControls)
    }

    /** 再生を動かすコマンドだけがメニューを畳む。音量と CM スキップ設定は再生位置を変えないので対象外。 */
    @Test
    fun onlyPlaybackDrivingRemoteCommandsDismissOverlays() {
        val dismissing = listOf(
            HonomiRemoteCommand.OpenLive("gr011"),
            HonomiRemoteCommand.OpenRecording(42, 0.0),
            HonomiRemoteCommand.Play,
            HonomiRemoteCommand.Pause,
            HonomiRemoteCommand.Stop,
            HonomiRemoteCommand.SeekRelative(10.0),
            HonomiRemoteCommand.SeekTo(930.0),
            HonomiRemoteCommand.SkipChapter(HonomiRemoteSkipDirection.NEXT),
            HonomiRemoteCommand.SkipCM,
        )
        dismissing.forEach { assertTrue(it.toString(), shouldDismissPlayerOverlaysForRemoteCommand(it)) }

        val preserving = listOf(
            HonomiRemoteCommand.VolumeUp,
            HonomiRemoteCommand.VolumeDown,
            HonomiRemoteCommand.VolumeMute,
            HonomiRemoteCommand.SetVolume(45),
            HonomiRemoteCommand.SetCMSkipMode(CmSkipMode.AUTO),
            HonomiRemoteCommand.CycleAudioTrack,
            HonomiRemoteCommand.ToggleSubtitle,
            HonomiRemoteCommand.CycleSubtitleLanguage,
            HonomiRemoteCommand.SetPlaybackSpeed(1.5f),
            HonomiRemoteCommand.CyclePlaybackSpeed,
            HonomiRemoteCommand.NextTrack,
            HonomiRemoteCommand.PreviousTrack,
            HonomiRemoteCommand.DataBroadcastKey("data"),
        )
        preserving.forEach { assertFalse(it.toString(), shouldDismissPlayerOverlaysForRemoteCommand(it)) }
    }

    /**
     * リモコンの Stop は leavePlayback() へ直行し、leavePlayback() はメニューの状態を消さない。
     * 畳んでおかないと開いたままのおすすめメニューが次の再生セッションへ持ち越される。
     */
    @Test
    fun remoteStopDoesNotLeakAnOpenMenuIntoTheNextPlayback() {
        val state = PlayerPresentationState()
        state.enterRecorded(recording())
        state.isPlayerSubMenuOpen = true

        state.dismissPlayerOverlaysForRemoteControl()
        state.leavePlayback()
        state.enterRecorded(recording(id = 2))

        assertFalse(state.isPlayerSubMenuOpen)
    }

    @Test
    fun enterLiveResetsInitialPlaybackPositionMsFromPriorRecordedSession() {
        val state = PlayerPresentationState()
        state.enterRecorded(recording(), initialPositionMs = 123_456L)
        assertEquals(123_456L, state.session.initialPlaybackPositionMs)

        state.enterLive(channel())
        assertEquals(0L, state.session.initialPlaybackPositionMs)
    }

    @Test
    fun enterSmbTracksSaveHistoryFlagAndIncrementsLaunchSerial() {
        val state = PlayerPresentationState()
        val item = com.beeregg2001.komorebi.data.smb.SmbItem(
            name = "movie.mp4",
            path = "smb://nas/share/movie.mp4",
            isDirectory = false,
            size = 1024L,
            lastModified = 100L,
        )
        state.enterSmb(item, initialPositionMs = 42_000L, saveHistory = true)
        val firstSerial = state.session.smbLaunchSerial
        assertEquals(PlaybackTarget.Smb(item, saveHistory = true), state.playbackTarget)
        assertEquals(42_000L, state.session.initialPlaybackPositionMs)

        state.enterSmb(item, initialPositionMs = 0L, saveHistory = false)
        assertEquals(PlaybackTarget.Smb(item, saveHistory = false), state.playbackTarget)
        assertEquals(0L, state.session.initialPlaybackPositionMs)
        assertEquals(firstSerial + 1L, state.session.smbLaunchSerial)
    }

    @Test
    fun enterJellyfinAudio_setsQueuePinningStartTrackOnShuffleAndIncrementsLaunchSerial() {
        val state = PlayerPresentationState()
        val tracks = listOf(audioTrack("t1"), audioTrack("t2"), audioTrack("t3"))

        state.enterJellyfinAudio(emptyList())
        assertEquals(PlaybackTarget.None, state.playbackTarget)
        assertEquals(0L, state.session.jellyfinAudioLaunchSerial)

        state.enterJellyfinAudio(
            tracks = tracks,
            startIndex = 1,
            shuffle = true,
            repeatMode = AudioRepeatMode.ALL,
            origin = JellyfinAudioOrigin.LIBRARY_ALBUM,
            initialPositionMs = 5_000L,
        )

        val target = requireNotNull(state.jellyfinAudioPlayback)
        assertEquals(1L, state.session.jellyfinAudioLaunchSerial)
        assertEquals(0, target.currentIndex)
        assertEquals("t2", target.currentTrack?.id)
        assertEquals(tracks, target.unshuffledQueue)
        assertEquals(tracks.map { it.id }.toSet(), target.queue.map { it.id }.toSet())
        assertTrue(target.isShuffled)
        assertEquals(AudioRepeatMode.ALL, target.repeatMode)
        assertEquals(JellyfinAudioOrigin.LIBRARY_ALBUM, target.origin)
        assertEquals(5_000L, state.session.initialPlaybackPositionMs)
        assertEquals("t2", state.returnState.lastPlayedJellyfinItemId)
        assertEquals("t2", state.returnState.lastSelectedProgramId)
        assertNull(state.returnState.lastSelectedChannelId)
        assertFalse(state.isMiniPlayerMode)
    }

    @Test
    fun switchAudioTrack_preservesSessionSerialAndMiniPlayerWithoutRemovingPlayer() {
        val state = PlayerPresentationState()
        val tracks = listOf(audioTrack("t1"), audioTrack("t2"), audioTrack("t3"))
        state.enterJellyfinAudio(tracks, startIndex = 0)
        val initialSession = requireNotNull(state.session.playbackSession)
        val initialSerial = state.session.jellyfinAudioLaunchSerial
        val removals = mutableListOf<PlaybackTarget>()
        state.session.controller.registerBeforePlayerRemoval { removals += it }
        state.enterMiniPlayer()

        assertFalse(state.session.switchAudioTrack(-1))
        assertFalse(state.session.switchAudioTrack(3))
        assertTrue(state.session.switchAudioTrack(2, initialPositionMs = 1_234L))

        val target = requireNotNull(state.jellyfinAudioPlayback)
        assertEquals(2, target.currentIndex)
        assertEquals("t3", target.currentTrack?.id)
        assertEquals(1_234L, state.session.initialPlaybackPositionMs)
        assertEquals("t3", state.returnState.lastPlayedJellyfinItemId)
        assertEquals("t3", state.returnState.lastSelectedProgramId)
        assertSame(initialSession, state.session.playbackSession)
        assertEquals(initialSerial, state.session.jellyfinAudioLaunchSerial)
        assertTrue(removals.isEmpty())
        assertTrue(state.isMiniPlayerMode)
    }

    @Test
    fun nextAndPreviousAudioTrack_respectRepeatModesAndManualFlag() {
        val state = PlayerPresentationState()
        val tracks = listOf(audioTrack("t1"), audioTrack("t2"))

        // OFF: stops at boundaries
        state.enterJellyfinAudio(tracks, startIndex = 0, repeatMode = AudioRepeatMode.OFF)
        assertFalse(state.session.previousAudioTrack())
        assertTrue(state.session.nextAudioTrack(manual = true))
        assertEquals("t2", state.jellyfinAudioPlayback?.currentTrack?.id)
        assertFalse(state.session.nextAudioTrack(manual = true))
        assertFalse(state.session.nextAudioTrack(manual = false))

        // ALL: wraps in both directions
        state.session.cycleAudioRepeatMode()
        assertEquals(AudioRepeatMode.ALL, state.jellyfinAudioPlayback?.repeatMode)
        assertTrue(state.session.nextAudioTrack(manual = false))
        assertEquals("t1", state.jellyfinAudioPlayback?.currentTrack?.id)
        assertTrue(state.session.previousAudioTrack())
        assertEquals("t2", state.jellyfinAudioPlayback?.currentTrack?.id)

        // ONE: manual next advances/wraps when queue.size > 1, auto-end returns false (player replays)
        state.session.cycleAudioRepeatMode()
        assertEquals(AudioRepeatMode.ONE, state.jellyfinAudioPlayback?.repeatMode)
        assertFalse(state.session.nextAudioTrack(manual = false))
        assertTrue(state.session.nextAudioTrack(manual = true))
        assertEquals("t1", state.jellyfinAudioPlayback?.currentTrack?.id)
        assertFalse(state.session.previousAudioTrack())

        // Wrap back to OFF
        assertEquals(AudioRepeatMode.OFF, state.session.cycleAudioRepeatMode())
    }

    @Test
    fun toggleAudioShuffle_pinsCurrentTrackWhenEnablingAndRestoresOrderWhenDisabling() {
        val state = PlayerPresentationState()
        val tracks = listOf(audioTrack("t1"), audioTrack("t2"), audioTrack("t3"), audioTrack("t4"))
        state.enterJellyfinAudio(tracks, startIndex = 2, shuffle = false)

        assertTrue(state.session.toggleAudioShuffle())
        val shuffled = requireNotNull(state.jellyfinAudioPlayback)
        assertTrue(shuffled.isShuffled)
        assertEquals(0, shuffled.currentIndex)
        assertEquals("t3", shuffled.currentTrack?.id)
        assertEquals(tracks, shuffled.unshuffledQueue)

        assertTrue(state.session.toggleAudioShuffle())
        val unshuffled = requireNotNull(state.jellyfinAudioPlayback)
        assertFalse(unshuffled.isShuffled)
        assertEquals(tracks, unshuffled.queue)
        assertEquals(2, unshuffled.currentIndex)
        assertEquals("t3", unshuffled.currentTrack?.id)
    }

    @Test
    fun jellyfinAudioMiniPlayer_restoresFullscreenOnBackBeforeLeaving() {
        val state = PlayerPresentationState()
        state.enterJellyfinAudio(listOf(audioTrack("t1"), audioTrack("t2")))

        assertTrue(state.enterMiniPlayer())
        assertTrue(state.isMiniPlayerMode)
        assertTrue(state.returnState.isReturningFromPlayer)

        assertEquals(PlaybackBackResult.RestoredFullscreen, state.handleBack())
        assertFalse(state.isMiniPlayerMode)
        assertFalse(state.returnState.isReturningFromPlayer)
        assertTrue(state.isPlaybackActive)

        assertEquals(PlaybackBackResult.Handled, state.handleBack())
        assertFalse(state.isPlaybackActive)
    }

    private fun audioTrack(id: String) = JellyfinVodItem(
        id = id,
        name = "Track $id",
        type = JellyfinVodItem.TYPE_AUDIO,
        artists = listOf("Artist"),
        albumName = "Album",
        runTimeTicks = 180_000L * JellyfinVodItem.TICKS_PER_MS,
    )

    private fun channel(id: String = "gr-test") = Channel(
        id = id,
        displayChannelId = "gr011",
        name = "Test Channel",
        channelNumber = "011",
        networkId = 1,
        serviceId = 1,
        type = "GR",
        isWatchable = true,
        isDisplay = true,
        programPresent = null,
        programFollowing = null,
        remocon_Id = 1,
    )

    private fun recording(id: Int = 42) = RecordedProgram(
        id = id,
        title = "Test Recording",
        description = "",
        startTime = "2026-08-09T00:00:00+09:00",
        endTime = "2026-08-09T01:00:00+09:00",
        duration = 3600.0,
        isPartiallyRecorded = false,
        recordedVideo = RecordedVideo(
            id = id,
            status = "Recorded",
            filePath = "/recordings/test.ts",
            duration = 3600.0,
            containerFormat = "MPEG-TS",
            videoCodec = "H.264",
            audioCodec = "AAC-LC",
        ),
    )
}
