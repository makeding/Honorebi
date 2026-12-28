package com.beeregg2001.komorebi.media

import com.beeregg2001.komorebi.data.model.CmSkipMode
import com.beeregg2001.komorebi.data.remote.HonomiRemoteCommand
import com.beeregg2001.komorebi.data.remote.HonomiRemoteSkipDirection
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RemoteTransportGateTest {

    @Test
    fun switchingRejectsTransportExceptStop() {
        assertFalse(shouldDispatchRemoteTransport(HonomiRemoteCommand.Play, "Recorded", true))
        assertFalse(shouldDispatchRemoteTransport(HonomiRemoteCommand.Pause, "Recorded", true))
        assertFalse(shouldDispatchRemoteTransport(HonomiRemoteCommand.SeekRelative(15.0), "Recorded", true))
        assertTrue(shouldDispatchRemoteTransport(HonomiRemoteCommand.Stop, "Recorded", true))
    }

    @Test
    fun seekRequiresAReadyRecordedPlayback() {
        assertTrue(shouldDispatchRemoteTransport(HonomiRemoteCommand.SeekRelative(15.0), "Recorded", false))
        assertFalse(shouldDispatchRemoteTransport(HonomiRemoteCommand.SeekRelative(15.0), "Live", false))
    }

    /** 進捗バー・チャプター・CM スキップも、相対シークと同じ「録画再生が整っている」条件で揃える。 */
    @Test
    fun progressBarAndChapterCommandsFollowTheSeekGate() {
        val seekCommands = listOf(
            HonomiRemoteCommand.SeekTo(930.0),
            HonomiRemoteCommand.SkipChapter(HonomiRemoteSkipDirection.NEXT),
            HonomiRemoteCommand.SkipChapter(HonomiRemoteSkipDirection.PREVIOUS),
            HonomiRemoteCommand.SkipCM,
        )
        seekCommands.forEach { command ->
            assertTrue(shouldDispatchRemoteTransport(command, "Recorded", false))
            assertFalse(shouldDispatchRemoteTransport(command, "Live", false))
            assertFalse(shouldDispatchRemoteTransport(command, "Idle", false))
            assertFalse(shouldDispatchRemoteTransport(command, "Recorded", true))
        }
    }

    @Test
    fun opensAreOwnedByTheRootScreen() {
        assertFalse(shouldDispatchRemoteTransport(HonomiRemoteCommand.OpenLive("gr011"), "Live", false))
        assertFalse(shouldDispatchRemoteTransport(HonomiRemoteCommand.OpenRecording(42, 0.0), "Recorded", false))
    }

    /** CM スキップ設定はアプリ全体の設定なので、再生セッション側ではなく MainRootScreen が受ける。 */
    @Test
    fun cmSkipModeChangesAreOwnedByTheRootScreen() {
        assertFalse(shouldDispatchRemoteTransport(HonomiRemoteCommand.SetCMSkipMode(CmSkipMode.AUTO), "Recorded", false))
        assertFalse(shouldDispatchRemoteTransport(HonomiRemoteCommand.SetCMSkipMode(CmSkipMode.OFF), "Idle", false))
    }

    @Test
    fun volumeControlsAreAlwaysAvailable() {
        assertTrue(shouldDispatchRemoteTransport(HonomiRemoteCommand.VolumeUp, "Idle", false))
        assertTrue(shouldDispatchRemoteTransport(HonomiRemoteCommand.VolumeDown, "Live", true))
        assertTrue(shouldDispatchRemoteTransport(HonomiRemoteCommand.VolumeMute, "Recorded", true))
        assertTrue(shouldDispatchRemoteTransport(HonomiRemoteCommand.VolumeUp, "Input", false))
        assertTrue(shouldDispatchRemoteTransport(HonomiRemoteCommand.SetVolume(50), "Idle", false))
        assertTrue(shouldDispatchRemoteTransport(HonomiRemoteCommand.SetVolume(75), "Live", true))
    }

    @Test
    fun externalInputRejectsPlayPauseAndSeek() {
        assertFalse(shouldDispatchRemoteTransport(HonomiRemoteCommand.Play, "Input", false))
        assertFalse(shouldDispatchRemoteTransport(HonomiRemoteCommand.Pause, "Input", false))
        assertFalse(shouldDispatchRemoteTransport(HonomiRemoteCommand.SeekRelative(10.0), "Input", false))
        assertTrue(shouldDispatchRemoteTransport(HonomiRemoteCommand.Stop, "Input", false))
    }

    @Test
    fun jellyfinAudioAcceptsPlaySeekAndSpeedWhileRejectingVideoOnlyCommands() {
        assertTrue(shouldDispatchRemoteTransport(HonomiRemoteCommand.Play, "JellyfinAudio", false))
        assertTrue(shouldDispatchRemoteTransport(HonomiRemoteCommand.Pause, "JellyfinAudio", false))
        assertTrue(shouldDispatchRemoteTransport(HonomiRemoteCommand.Stop, "JellyfinAudio", false))
        assertTrue(shouldDispatchRemoteTransport(HonomiRemoteCommand.SeekRelative(15.0), "JellyfinAudio", false))
        assertTrue(shouldDispatchRemoteTransport(HonomiRemoteCommand.SeekTo(60.0), "JellyfinAudio", false))
        assertTrue(shouldDispatchRemoteTransport(HonomiRemoteCommand.SetPlaybackSpeed(1.25f), "JellyfinAudio", false))
        assertTrue(shouldDispatchRemoteTransport(HonomiRemoteCommand.CyclePlaybackSpeed, "JellyfinAudio", false))

        assertTrue(shouldDispatchRemoteTransport(HonomiRemoteCommand.NextTrack, "JellyfinAudio", false))
        assertTrue(shouldDispatchRemoteTransport(HonomiRemoteCommand.PreviousTrack, "JellyfinAudio", false))
        assertTrue(shouldDispatchRemoteTransport(HonomiRemoteCommand.ToggleKaraoke, "JellyfinAudio", false))
        assertFalse(shouldDispatchRemoteTransport(HonomiRemoteCommand.ToggleLCrop, "JellyfinAudio", false))
        assertTrue(shouldDispatchRemoteTransport(HonomiRemoteCommand.ToggleLCrop, "Live", false))
        assertTrue(shouldDispatchRemoteTransport(HonomiRemoteCommand.ToggleLCrop, "Recorded", false))
        assertTrue(shouldDispatchRemoteTransport(HonomiRemoteCommand.ToggleLCrop, "Smb", false))
        assertTrue(shouldDispatchRemoteTransport(HonomiRemoteCommand.ToggleLCrop, "Jellyfin", false))
        assertFalse(shouldDispatchRemoteTransport(HonomiRemoteCommand.ToggleLCrop, "Live", true))
        assertTrue(shouldDispatchRemoteTransport(HonomiRemoteCommand.TakeCapture, "Live", false))
        assertTrue(shouldDispatchRemoteTransport(HonomiRemoteCommand.TakeCapture, "Recorded", false))
        assertFalse(shouldDispatchRemoteTransport(HonomiRemoteCommand.TakeCapture, "Smb", false))
        assertFalse(shouldDispatchRemoteTransport(HonomiRemoteCommand.TakeCapture, "JellyfinAudio", false))
        assertFalse(shouldDispatchRemoteTransport(HonomiRemoteCommand.TakeCapture, "Live", true))
        assertTrue(shouldDispatchRemoteTransport(HonomiRemoteCommand.ToggleComment, "Live", false))
        assertTrue(shouldDispatchRemoteTransport(HonomiRemoteCommand.ToggleComment, "Recorded", false))
        assertFalse(shouldDispatchRemoteTransport(HonomiRemoteCommand.ToggleComment, "Jellyfin", false))
        assertFalse(shouldDispatchRemoteTransport(HonomiRemoteCommand.ToggleComment, "Live", true))
        assertTrue(shouldDispatchRemoteTransport(HonomiRemoteCommand.ToggleScreenOff, "Live", false))
        assertTrue(shouldDispatchRemoteTransport(HonomiRemoteCommand.ToggleScreenOff, "Recorded", false))
        assertTrue(shouldDispatchRemoteTransport(HonomiRemoteCommand.ToggleScreenOff, "Smb", false))
        assertTrue(shouldDispatchRemoteTransport(HonomiRemoteCommand.ToggleScreenOff, "Jellyfin", false))
        assertTrue(shouldDispatchRemoteTransport(HonomiRemoteCommand.ToggleScreenOff, "JellyfinAudio", false))
        assertFalse(shouldDispatchRemoteTransport(HonomiRemoteCommand.ToggleScreenOff, "Idle", false))
        assertFalse(shouldDispatchRemoteTransport(HonomiRemoteCommand.ToggleScreenOff, "Live", true))
        assertFalse(
            shouldDispatchRemoteTransport(
                HonomiRemoteCommand.SetSleepTimer(com.beeregg2001.komorebi.data.remote.HonomiRemoteSleepTimerMode.DURATION, 30),
                "Live",
                false,
            )
        )
        assertFalse(shouldDispatchRemoteTransport(HonomiRemoteCommand.SkipChapter(HonomiRemoteSkipDirection.NEXT), "JellyfinAudio", false))
        assertFalse(shouldDispatchRemoteTransport(HonomiRemoteCommand.SkipCM, "JellyfinAudio", false))
        assertFalse(shouldDispatchRemoteTransport(HonomiRemoteCommand.CycleAudioTrack, "JellyfinAudio", false))
        assertFalse(shouldDispatchRemoteTransport(HonomiRemoteCommand.ToggleSubtitle, "JellyfinAudio", false))
        assertFalse(shouldDispatchRemoteTransport(HonomiRemoteCommand.DataBroadcastKey("data"), "JellyfinAudio", false))
        assertFalse(shouldDispatchRemoteTransport(HonomiRemoteCommand.SeekRelative(10.0), "JellyfinAudio", true))
    }

    @Test
    fun jellyfinTransportAllowsHonomiTVPlaybackWithExistingSafetyGates() {
        assertTrue(shouldDispatchJellyfinTransport("Pause", "Recorded", false))
        assertTrue(shouldDispatchJellyfinTransport("Unpause", "Live", false))
        assertTrue(shouldDispatchJellyfinTransport("PlayPause", "Recorded", false))
        assertTrue(shouldDispatchJellyfinTransport("Stop", "Live", true))
        assertFalse(shouldDispatchJellyfinTransport("Pause", "Recorded", true))
        assertFalse(shouldDispatchJellyfinTransport("PlayPause", "Input", false))

        assertTrue(shouldDispatchJellyfinTransport("Seek", "Recorded", false))
        assertTrue(shouldDispatchJellyfinTransport("Rewind", "Smb", false))
        assertTrue(shouldDispatchJellyfinTransport("FastForward", "Jellyfin", false))
        assertFalse(shouldDispatchJellyfinTransport("Seek", "Live", false))
        assertFalse(shouldDispatchJellyfinTransport("Rewind", "Live", false))
        assertFalse(shouldDispatchJellyfinTransport("FastForward", "Recorded", true))

        assertTrue(shouldDispatchJellyfinTransport("NextTrack", "Jellyfin", false))
        assertTrue(shouldDispatchJellyfinTransport("PreviousTrack", "JellyfinAudio", false))
        assertFalse(shouldDispatchJellyfinTransport("NextTrack", "Recorded", false))
        assertFalse(shouldDispatchJellyfinTransport("PreviousTrack", "Live", false))
    }
}
