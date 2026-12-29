package com.beeregg2001.komorebi.ui.player

import com.beeregg2001.komorebi.data.remote.HonomiRemoteCommand

enum class PlaybackBackResult { Ignored, Handled, RestoredFullscreen }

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
