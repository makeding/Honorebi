package moe.huggy.honorebi.viewmodel

import com.beeregg2001.komorebi.data.DataBroadcastingVirtualRemoteMode
import com.beeregg2001.komorebi.data.HomeSection
import com.beeregg2001.komorebi.data.JellyfinAudioAutoKaraokeMode
import com.beeregg2001.komorebi.data.SettingsRepository
import com.beeregg2001.komorebi.data.remote.CastAccessMode
import com.beeregg2001.komorebi.data.remote.RemoteVolumeControlMode

enum class CommentParameter { SPEED, FONT_SIZE, OPACITY, MAX_LINES }

/** The caller owns cancellation and any feedback that must follow a completed write. */
internal class SettingsActions(private val repository: SettingsRepository) {
    private fun Boolean.preference() = if (this) "ON" else "OFF"

    suspend fun setStartupTab(value: String) =
        repository.saveString(SettingsRepository.STARTUP_TAB, value)
    suspend fun setPreferredStreamSource(value: String) =
        repository.saveString(SettingsRepository.PREFERRED_STREAM_SOURCE, value)
    suspend fun setGeminiApiKey(value: String) =
        repository.saveString(SettingsRepository.GEMINI_API_KEY, value)
    suspend fun setAppTheme(value: String) =
        repository.saveString(SettingsRepository.APP_THEME, value)
    suspend fun setHomePickupGenre(value: String) =
        repository.saveString(SettingsRepository.HOME_PICKUP_GENRE, value)
    suspend fun setHomePickupTime(value: String) =
        repository.saveString(SettingsRepository.HOME_PICKUP_TIME, value)
    suspend fun setDefaultRecordListView(value: String) =
        repository.saveString(SettingsRepository.DEFAULT_RECORD_LIST_VIEW, value)
    suspend fun setLiveQuality(value: String) =
        repository.saveString(SettingsRepository.LIVE_QUALITY, value)
    suspend fun setVideoQuality(value: String) =
        repository.saveString(SettingsRepository.VIDEO_QUALITY, value)
    suspend fun setSubtitleFont(value: String) =
        repository.saveString(SettingsRepository.SUBTITLE_FONT, value)
    suspend fun setAudioOutputMode(value: String) =
        repository.saveString(SettingsRepository.AUDIO_OUTPUT_MODE, value)
    suspend fun setPlayerUiMode(value: String) =
        repository.saveString(SettingsRepository.PLAYER_UI_MODE, value)
    suspend fun setAutoCmSkip(value: String) =
        repository.saveString(SettingsRepository.AUTO_CM_SKIP, value)
    suspend fun setRecordedSeekStepSeconds(value: String) =
        repository.saveString(SettingsRepository.RECORDED_SEEK_STEP_SECONDS, value)
    suspend fun setSmbTitleMode(value: String) =
        repository.saveString(SettingsRepository.SMB_TITLE_MODE, value)
    suspend fun setSmbSubtitleStyle(value: String) =
        repository.saveString(SettingsRepository.SMB_SUBTITLE_STYLE, value)
    suspend fun setSmbSubtitleSize(value: String) =
        repository.saveString(SettingsRepository.SMB_SUBTITLE_SIZE, value)
    suspend fun setSubtitleCommentLayer(value: String) =
        repository.saveString(SettingsRepository.SUBTITLE_COMMENT_LAYER, value)
    suspend fun setCommentEngine(value: String) =
        repository.saveString(SettingsRepository.COMMENT_ENGINE, value)

    suspend fun setLateNightWatchMode(enabled: Boolean) =
        repository.saveString(SettingsRepository.LATE_NIGHT_WATCH_MODE, enabled.preference())
    suspend fun setSpoilerBlurEnabled(enabled: Boolean) =
        repository.saveString(SettingsRepository.SPOILER_BLUR_ENABLED, enabled.preference())
    suspend fun setJikkyoFestivalAlert(enabled: Boolean) =
        repository.saveString(SettingsRepository.JIKKYO_FESTIVAL_ALERT, enabled.preference())
    suspend fun setCmPanicZapEnabled(enabled: Boolean) =
        repository.saveString(SettingsRepository.CM_PANIC_ZAP_ENABLED, enabled.preference())
    suspend fun setCommentWordCounter(enabled: Boolean) =
        repository.saveString(SettingsRepository.COMMENT_WORD_COUNTER, enabled.preference())
    suspend fun setRandomGachaEnabled(enabled: Boolean) =
        repository.saveString(SettingsRepository.RANDOM_GACHA_ENABLED, enabled.preference())
    suspend fun setLiveSubtitleDefault(enabled: Boolean) =
        repository.saveString(SettingsRepository.LIVE_SUBTITLE_DEFAULT, enabled.preference())
    suspend fun setVideoSubtitleDefault(enabled: Boolean) =
        repository.saveString(SettingsRepository.VIDEO_SUBTITLE_DEFAULT, enabled.preference())
    suspend fun setPreferOriginalMpegTs(enabled: Boolean) =
        repository.saveString(SettingsRepository.PREFER_ORIGINAL_MPEG_TS, enabled.preference())
    suspend fun setLabAllowMirakurunDual(enabled: Boolean) =
        repository.saveString(SettingsRepository.LAB_ALLOW_MIRAKURUN_DUAL, enabled.preference())
    suspend fun setSmbSubtitleEnabled(enabled: Boolean) =
        repository.saveString(SettingsRepository.SMB_SUBTITLE_ENABLED, enabled.preference())
    suspend fun setExcludePaidBroadcasts(enabled: Boolean) =
        repository.saveString(SettingsRepository.EXCLUDE_PAID_BROADCASTS, enabled.preference())
    suspend fun setCommentDefaultDisplay(enabled: Boolean) =
        repository.saveString(SettingsRepository.COMMENT_DEFAULT_DISPLAY, enabled.preference())

    suspend fun setTifShowTunerInputs(enabled: Boolean) =
        repository.saveBoolean(SettingsRepository.TIF_SHOW_TUNER_INPUTS, enabled)
    suspend fun setReceiveBetaUpdates(enabled: Boolean) =
        repository.saveBoolean(SettingsRepository.RECEIVE_BETA_UPDATES, enabled)
    suspend fun setHideLauncherAppLabels(enabled: Boolean) =
        repository.saveBoolean(SettingsRepository.HIDE_LAUNCHER_APP_LABELS, enabled)

    suspend fun setCommentParameter(parameter: CommentParameter, value: String) {
        val key = when (parameter) {
            CommentParameter.SPEED -> SettingsRepository.COMMENT_SPEED
            CommentParameter.FONT_SIZE -> SettingsRepository.COMMENT_FONT_SIZE
            CommentParameter.OPACITY -> SettingsRepository.COMMENT_OPACITY
            CommentParameter.MAX_LINES -> SettingsRepository.COMMENT_MAX_LINES
        }
        repository.saveString(key, value)
    }

    suspend fun setAutoKaraokeMode(mode: JellyfinAudioAutoKaraokeMode) =
        repository.saveString(SettingsRepository.JELLYFIN_AUDIO_AUTO_KARAOKE_MODE, mode.prefValue)
    suspend fun setCastAccessMode(mode: CastAccessMode) =
        repository.saveString(SettingsRepository.CAST_ACCESS_MODE, mode.name)
    suspend fun setRemoteVolumeControlMode(mode: RemoteVolumeControlMode) =
        repository.saveString(SettingsRepository.REMOTE_VOLUME_CONTROL_MODE, mode.name)
    suspend fun setHomeSectionEnabled(section: HomeSection, enabled: Boolean) =
        repository.setHomeSectionEnabled(section, enabled)
    suspend fun setTrustLocalSelfSignedCerts(enabled: Boolean) = repository.setTrustLocalSelfSignedCerts(enabled)
    suspend fun unlockDebugMenu() = repository.saveDebugMenuEnabled(true)
    suspend fun setPlayerDrmEnabled(enabled: Boolean) = repository.savePlayerDrmEnabled(enabled)
    suspend fun setDataBroadcastingZipcode(zipcode: String) = repository.setDataBroadcastingZipcode(zipcode)
    suspend fun setDataBroadcastingPrefectureCode(code: Int?) = repository.setDataBroadcastingPrefectureCode(code)
    suspend fun setDataBroadcastingAllowExternalNetwork(enabled: Boolean) =
        repository.setDataBroadcastingAllowExternalNetwork(enabled)
    suspend fun setDataBroadcastingVirtualRemoteMode(mode: DataBroadcastingVirtualRemoteMode) =
        repository.setDataBroadcastingVirtualRemoteMode(mode)
    suspend fun setDataBroadcastingPreloadB24(enabled: Boolean) = repository.setDataBroadcastingPreloadB24(enabled)
}
