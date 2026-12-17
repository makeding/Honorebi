package com.beeregg2001.komorebi.ui.player

import com.beeregg2001.komorebi.ui.player.*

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
        val state = PlaybackSessionState()
        state.enterLive(channel())
        val previous = state.renderPlaybackTarget
        val released = mutableListOf<PlaybackTarget>()
        state.registerBeforePlayerRemoval {
            assertTrue(state.isPlaybackActive)
            assertEquals(previous, state.renderPlaybackTarget)
            released += it
        }
        state.playerShowOverlay = false
        state.handleBack()
        assertEquals(listOf(previous), released)
        assertEquals(PlaybackTarget.None, state.renderPlaybackTarget)
        state.leavePlayback()
        assertEquals(1, released.size)
    }

    @Test fun chromeMiniAndLiveSwitchKeepThePlayerButChangingSourceReleasesIt() {
        val state = PlaybackSessionState()
        state.enterLive(channel())
        val released = mutableListOf<PlaybackTarget>()
        state.registerBeforePlayerRemoval { released += it }
        state.enterMiniPlayer()
        state.handleBack()
        state.handleBack() // Hide the information overlay.
        state.enterLive(channel())
        assertTrue(released.isEmpty())
        val previous = state.renderPlaybackTarget
        state.enterRecorded(recording())
        assertEquals(listOf(previous), released)
        assertTrue(state.renderPlaybackTarget is PlaybackTarget.Recorded)
    }

    @Test fun resetReleasesBeforeRemovalAndAnOldHostCannotUnregisterTheCurrentHost() {
        val state = PlaybackSessionState()
        state.enterLive(channel())
        val unregisterOld = state.registerBeforePlayerRemoval { error("Old host") }
        var releases = 0
        val unregisterCurrent = state.registerBeforePlayerRemoval {
            assertTrue(state.renderPlaybackTarget is PlaybackTarget.Live)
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
        val state = PlaybackSessionState()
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
    fun recordedBackRetiresSearchBeforeEndingSession() {
        val state = PlaybackSessionState()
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
        val state = PlaybackSessionState()
        val channel = channel()
        val recording = recording()

        state.enterLive(channel)
        assertEquals(PlaybackTarget.Live(channel), state.playbackTarget)
        assertEquals(channel.id, state.lastSelectedChannelId)

        state.enterRecorded(recording, initialPositionMs = 12_345L)
        assertEquals(PlaybackTarget.Recorded(recording), state.playbackTarget)
        assertEquals(12_345L, state.initialPlaybackPositionMs)
        assertEquals(recording.id, state.lastPlayedRecordingId)
        assertFalse(state.isMiniPlayerMode)
    }

    @Test
    fun enterMiniPlayer_marksReturningFromPlayerAndExitClearsIt() {
        val state = PlaybackSessionState()
        state.enterLive(channel())
        assertFalse(state.isReturningFromPlayer)

        assertTrue(state.enterMiniPlayer())
        assertTrue(state.isMiniPlayerMode)
        assertTrue(state.isReturningFromPlayer)

        state.exitMiniPlayer()
        assertFalse(state.isMiniPlayerMode)
        assertFalse(state.isReturningFromPlayer)
    }

    @Test
    fun resetPlayback_onlyResetsPlaybackOwnedState() {
        val state = PlaybackSessionState()
        state.enterLive(channel())
        state.initialPlaybackPositionMs = 7_000L
        state.isMiniPlayerMode = true
        state.isPlayerMiniListOpen = true
        state.playerShowOverlay = true
        state.playerIsManualOverlay = true
        state.playerIsPinnedOverlay = true
        state.playerIsSubMenuOpen = true
        state.isPlayerSubMenuOpen = true
        state.isPlayerSceneSearchOpen = true
        state.showPlayerControls = false
        state.isReturningFromPlayer = true

        state.resetPlayback()

        assertEquals(PlaybackTarget.None, state.playbackTarget)
        assertEquals(0L, state.initialPlaybackPositionMs)
        assertFalse(state.isMiniPlayerMode)
        assertFalse(state.isPlayerMiniListOpen)
        assertFalse(state.playerShowOverlay)
        assertFalse(state.playerIsManualOverlay)
        assertFalse(state.playerIsPinnedOverlay)
        assertFalse(state.playerIsSubMenuOpen)
        assertFalse(state.isPlayerSubMenuOpen)
        assertFalse(state.isPlayerSceneSearchOpen)
        assertTrue(state.showPlayerControls)
        assertFalse(state.isReturningFromPlayer)
    }

    @Test
    fun recordedSwitch_keepsTheSessionAndNeverClearsTheCurrentTarget() {
        val state = PlaybackSessionState()
        val first = recording(id = 42)
        val next = recording(id = 43)
        state.enterRecorded(first, initialPositionMs = 1_000L)
        val session = requireNotNull(state.playbackSession)

        assertTrue(state.beginRecordedSwitch(next, initialPositionMs = 2_000L, reason = PlaybackSwitchReason.NextEpisode))

        assertEquals(PlaybackTarget.Recorded(first), state.playbackTarget)
        assertEquals(PlaybackTarget.Recorded(next), state.renderPlaybackTarget)
        assertEquals(2_000L, state.renderInitialPlaybackPositionMs)
        assertSame(session, state.playbackSession)
        assertEquals(
            PlaybackPhase.Switching(
                from = PlaybackTarget.Recorded(first),
                to = PlaybackTarget.Recorded(next),
                reason = PlaybackSwitchReason.NextEpisode,
                initialPositionMs = 2_000L,
                token = state.recordedPlaybackToken,
            ),
            state.playbackPhase,
        )
        assertTrue(state.commitRecordedSwitch(state.recordedPlaybackToken))
        assertEquals(PlaybackTarget.Recorded(next), state.playbackTarget)
        assertEquals(PlaybackPhase.Playing(PlaybackTarget.Recorded(next)), state.playbackPhase)
        assertSame(session, state.playbackSession)
        assertEquals(2_000L, state.initialPlaybackPositionMs)
    }

    @Test
    fun failedRecordedSwitch_restoresThePreviousRecordingAndSession() {
        val state = PlaybackSessionState()
        val first = recording(id = 42)
        state.enterRecorded(first, initialPositionMs = 1_000L)
        val session = requireNotNull(state.playbackSession)

        assertTrue(state.beginRecordedSwitch(recording(id = 43), initialPositionMs = 2_000L, reason = PlaybackSwitchReason.QuickSelect))
        assertTrue(state.failRecordedSwitch(state.recordedPlaybackToken))

        assertEquals(PlaybackTarget.Recorded(first), state.playbackTarget)
        assertEquals(PlaybackTarget.Recorded(first), state.renderPlaybackTarget)
        assertEquals(1_000L, state.renderInitialPlaybackPositionMs)
        assertEquals(PlaybackPhase.Playing(PlaybackTarget.Recorded(first)), state.playbackPhase)
        assertEquals(1_000L, state.initialPlaybackPositionMs)
        assertSame(session, state.playbackSession)
    }

    @Test
    fun recordedSwitch_rejectsTheCurrentProgram() {
        val state = PlaybackSessionState()
        val current = recording(id = 42)
        state.enterRecorded(current)

        assertFalse(
            state.beginRecordedSwitch(
                current,
                reason = PlaybackSwitchReason.QuickSelect,
            )
        )
        assertEquals(PlaybackPhase.Playing(PlaybackTarget.Recorded(current)), state.playbackPhase)
    }

    @Test
    fun recordedSwitch_ignoresReadyAndFailureFromAnotherAttemptOrSession() {
        val state = PlaybackSessionState()
        val first = recording(id = 42)
        state.enterRecorded(first)
        assertTrue(state.beginRecordedSwitch(recording(id = 43), reason = PlaybackSwitchReason.NextEpisode))
        val token = state.recordedPlaybackToken
        val staleAttempt = token.copy(attemptId = token.attemptId - 1)
        val staleEpoch = token.copy(sessionEpoch = token.sessionEpoch + 1)

        assertFalse(state.commitRecordedSwitch(staleAttempt))
        assertFalse(state.failRecordedSwitch(staleEpoch))
        assertEquals(PlaybackPhase.Switching::class, state.playbackPhase::class)
        assertTrue(state.failRecordedSwitch(token))
        assertEquals(PlaybackPhase.Playing(PlaybackTarget.Recorded(first)), state.playbackPhase)
    }

    @Test
    fun leavePlayback_endsTheSessionAndReturnsToIdle() {
        val state = PlaybackSessionState()
        state.enterRecorded(recording())

        state.leavePlayback()

        assertEquals(PlaybackTarget.None, state.playbackTarget)
        assertEquals(PlaybackPhase.Idle, state.playbackPhase)
        assertNull(state.playbackSession)
    }

    @Test
    fun recordedSwitch_isLatestWinsAndRejectsSupersededCallbacks() {
        val state = PlaybackSessionState()
        val first = recording(id = 42)
        state.enterRecorded(first)
        val firstToken = state.recordedPlaybackToken

        assertTrue(state.beginRecordedSwitch(recording(id = 43), reason = PlaybackSwitchReason.NextEpisode))
        val secondToken = state.recordedPlaybackToken
        assertTrue(state.beginRecordedSwitch(recording(id = 44), reason = PlaybackSwitchReason.QuickSelect))
        val thirdToken = state.recordedPlaybackToken

        assertFalse(state.isCurrentRecordedPlayback(firstToken))
        assertFalse(state.commitRecordedSwitch(secondToken))
        assertFalse(state.failRecordedSwitch(secondToken))
        assertTrue(state.commitRecordedSwitch(thirdToken))
        assertEquals(44, state.recordedPlayback?.program?.id)
    }

    @Test
    fun failedRecordedSwitch_issuesANewTokenForTheRollbackProgram() {
        val state = PlaybackSessionState()
        val first = recording(id = 42)
        state.enterRecorded(first)
        val originalToken = state.recordedPlaybackToken
        assertTrue(state.beginRecordedSwitch(recording(id = 43), reason = PlaybackSwitchReason.NextEpisode))
        val failedToken = state.recordedPlaybackToken

        assertTrue(state.failRecordedSwitch(failedToken))

        assertEquals(first.id, state.recordedPlaybackToken.programId)
        assertFalse(state.isCurrentRecordedPlayback(originalToken))
        assertFalse(state.isCurrentRecordedPlayback(failedToken))
    }

    @Test
    fun playbackOpenIntent_crossTypeRequestsAreLatestWinsAndLocalPlaybackInvalidatesIt() {
        val state = PlaybackSessionState()
        val recordingIntent = state.beginPlaybackOpenIntent()
        val liveIntent = state.beginPlaybackOpenIntent()

        assertFalse(state.completePlaybackOpenIntent(recordingIntent))
        assertTrue(state.completePlaybackOpenIntent(liveIntent))
        val liveThenRecording = state.beginPlaybackOpenIntent()
        state.beginPlaybackOpenIntent()
        assertFalse(state.completePlaybackOpenIntent(liveThenRecording))

        val pending = state.beginPlaybackOpenIntent()
        state.enterLive(channel())
        assertFalse(state.completePlaybackOpenIntent(pending))
    }

    @Test
    fun playbackSession_livesUntilLeaveEvenWhenOrdinaryEnterChangesTarget() {
        val state = PlaybackSessionState()
        state.enterLive(channel())
        val firstSession = requireNotNull(state.playbackSession)

        state.enterLive(channel(id = "gr-next"))

        assertSame(firstSession, state.playbackSession)
        assertEquals(PlaybackTarget.Live(channel(id = "gr-next")), state.playbackTarget)

        state.leavePlayback()
        state.enterLive(channel(id = "gr-after-leave"))

        val secondSession = requireNotNull(state.playbackSession)
        assertFalse(firstSession == secondSession)
        assertTrue(secondSession.epoch > firstSession.epoch)
        assertEquals(PlaybackPhase.Playing(PlaybackTarget.Live(channel(id = "gr-after-leave"))), state.playbackPhase)
    }

    /**
     * 再生終了後のおすすめメニューは自動では引っ込まないため、
     * リモコンから再生を動かしたときに閉じられないと本編がメニューに隠れたままになる。
     */
    @Test
    fun remoteControlPlaybackDismissesStickyPlayerOverlays() {
        val state = PlaybackSessionState()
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
            HonomiRemoteCommand.SetCMSkipMode(CmSkipMode.AUTO),
            HonomiRemoteCommand.CycleAudioTrack,
            HonomiRemoteCommand.ToggleSubtitle,
            HonomiRemoteCommand.CycleSubtitleLanguage,
            HonomiRemoteCommand.SetPlaybackSpeed(1.5f),
            HonomiRemoteCommand.CyclePlaybackSpeed,
            HonomiRemoteCommand.ToggleLCrop,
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
        val state = PlaybackSessionState()
        state.enterRecorded(recording())
        state.isPlayerSubMenuOpen = true

        state.dismissPlayerOverlaysForRemoteControl()
        state.leavePlayback()
        state.enterRecorded(recording(id = 2))

        assertFalse(state.isPlayerSubMenuOpen)
    }

    @Test
    fun enterLiveResetsInitialPlaybackPositionMsFromPriorRecordedSession() {
        val state = PlaybackSessionState()
        state.enterRecorded(recording(), initialPositionMs = 123_456L)
        assertEquals(123_456L, state.initialPlaybackPositionMs)

        state.enterLive(channel())
        assertEquals(0L, state.initialPlaybackPositionMs)
    }

    @Test
    fun enterSmbTracksSaveHistoryFlagAndIncrementsLaunchSerial() {
        val state = PlaybackSessionState()
        val item = com.beeregg2001.komorebi.ui.video.smb.SmbItem(
            name = "movie.mp4",
            path = "smb://nas/share/movie.mp4",
            isDirectory = false,
            size = 1024L,
            lastModified = 100L,
        )
        state.enterSmb(item, initialPositionMs = 42_000L, saveHistory = true)
        val firstSerial = state.smbLaunchSerial
        assertEquals(PlaybackTarget.Smb(item, saveHistory = true), state.playbackTarget)
        assertEquals(42_000L, state.initialPlaybackPositionMs)

        state.enterSmb(item, initialPositionMs = 0L, saveHistory = false)
        assertEquals(PlaybackTarget.Smb(item, saveHistory = false), state.playbackTarget)
        assertEquals(0L, state.initialPlaybackPositionMs)
        assertEquals(firstSerial + 1L, state.smbLaunchSerial)
    }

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
