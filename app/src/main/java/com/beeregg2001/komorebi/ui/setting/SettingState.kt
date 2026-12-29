package com.beeregg2001.komorebi.ui.setting

import com.beeregg2001.komorebi.data.DataBroadcastingSettings
import com.beeregg2001.komorebi.data.DeepTvFeatureSettings
import com.beeregg2001.komorebi.data.HomeSectionVisibility
import com.beeregg2001.komorebi.data.PlayerClockMode
import com.beeregg2001.komorebi.data.StartupFocusTarget
import com.beeregg2001.komorebi.data.TifNoSignalAccentColor
import com.beeregg2001.komorebi.data.TifNoSignalStyle

import androidx.compose.runtime.*
import com.beeregg2001.komorebi.data.SettingsRepository
import com.beeregg2001.komorebi.util.SharedGson
import com.beeregg2001.komorebi.viewmodel.PostRecordingBatch
import com.beeregg2001.komorebi.viewmodel.SmbServer
import com.google.gson.reflect.TypeToken
import androidx.lifecycle.compose.collectAsStateWithLifecycle

@Stable
class SettingPreferences(
    val backendType: String,
    val edcbIp: String,
    val edcbPort: String,
    val edcbHttpPort: String,
    val epgStationIp: String,
    val epgStationPort: String,

    val konomiIp: String,
    val konomiPort: String,
    val mirakurunIp: String,
    val mirakurunPort: String,
    val preferredSource: String,
    val commentSpeed: String,
    val commentFontSize: String,
    val commentOpacity: String,
    val commentMaxLines: String,
    val commentDefaultDisplay: String,
    val commentEngine: String = "DFM_HARDWARE",
    val commentWordCounter: String = "ON",
    val liveQuality: String,
    val videoQuality: String,
    val liveSubtitleDefault: String,
    val videoSubtitleDefault: String,
    val subtitleFont: String,
    val subtitleCommentLayer: String,
    val audioOutputMode: String,
    val labAllowMirakurunDual: String,
    val postRecordingBatchList: List<PostRecordingBatch>,
    val geminiApiKey: String,
    val enableAiNormalization: String,
    val pickupGenre: String,
    val excludePaid: String,
    val lateNightWatchMode: String,
    val spoilerBlurEnabled: String,
    val jikkyoFestivalAlert: String,
    val cmPanicZapEnabled: String,
    val randomGachaEnabled: String = "ON",
    val pickupTime: String,
    val homeSectionVisibility: HomeSectionVisibility = HomeSectionVisibility(),
    val startupTab: String,
    val startupFocusTarget: StartupFocusTarget = StartupFocusTarget.SIDEBAR,
    val startupChannel: String,
    val timeFormat: String,
    val currentThemeName: String,
    val defaultRecordListView: String,
    val hideSubChannels: Boolean,
    val showBangumiChineseInfo: Boolean = SettingsRepository.defaultShowBangumiChineseInfo(),
    val tifHideEmptyInputs: Boolean = true,
    val tifShowTunerInputs: Boolean = false,
    val tifIntegrationEnabled: Boolean = true,
    val hideLauncherAppLabels: Boolean,
    val hideAppsTab: Boolean,
    val launcherAppColumns: String,
    val uiSoundEffectsMode: com.beeregg2001.komorebi.common.UiSoundEffectMode =
        com.beeregg2001.komorebi.common.UiSoundEffectMode.OFF,
    val focusScrollMode: com.beeregg2001.komorebi.data.FocusScrollMode =
        com.beeregg2001.komorebi.data.FocusScrollMode.SAFE_MARGIN,
    val edcbRecordPlayMethod: String,
    val smbServerList: List<SmbServer>,
// ★ 追加: 番組表設定
    val epgColumnCount: String,
    val epgFontSizeScale: String,
    val epgVisibleHours: String,
    val playerClockMode: PlayerClockMode = PlayerClockMode.ALWAYS_ON,
    val showLiveProgramTransitionTitle: Boolean = true,
    val tifNoSignalStyle: TifNoSignalStyle = TifNoSignalStyle.BANNER,
    val tifNoSignalAccentColor: TifNoSignalAccentColor = TifNoSignalAccentColor.RANDOM,
    val deepTvFeatures: DeepTvFeatureSettings = DeepTvFeatureSettings(),
    val dataBroadcasting: DataBroadcastingSettings = DataBroadcastingSettings(),
    val jellyfinEnabled: Boolean = false,
    val jellyfinUrl: String = "",
    val jellyfinUsername: String = "",
    val jellyfinUserId: String = "",
    val jellyfinAccessToken: String = "",
    val jellyfinDeviceId: String = "",
    val trustLocalSelfSignedCerts: Boolean = false,
)

@Composable
fun rememberSettingPreferences(repository: SettingsRepository): SettingPreferences {
    val gson = SharedGson.instance

    val batchListJson = repository.postRecordingBatchList.collectAsStateWithLifecycle(initialValue = "[]").value
    val batchList = remember(batchListJson) {
        try {
            val type = object : TypeToken<List<PostRecordingBatch>>() {}.type
            gson.fromJson<List<PostRecordingBatch>>(batchListJson, type) ?: emptyList()
        } catch (e: Exception) {
            emptyList()
        }
    }

    val smbListJson = repository.smbServerList.collectAsStateWithLifecycle(initialValue = "[]").value
    val smbList = remember(smbListJson) {
        try {
            val type = object : TypeToken<List<SmbServer>>() {}.type
            gson.fromJson<List<SmbServer>>(smbListJson, type) ?: emptyList()
        } catch (e: Exception) {
            emptyList()
        }
    }

    return SettingPreferences(
        backendType = repository.backendType.collectAsStateWithLifecycle(initialValue = "KONOMITV").value,
        edcbIp = repository.edcbIp.collectAsStateWithLifecycle(initialValue = "").value,
        edcbPort = repository.edcbPort.collectAsStateWithLifecycle(initialValue = "4510").value,
        edcbHttpPort = repository.edcbHttpPort.collectAsStateWithLifecycle(initialValue = "5510").value,
        epgStationIp = repository.epgStationIp.collectAsStateWithLifecycle(initialValue = "").value,
        epgStationPort = repository.epgStationPort.collectAsStateWithLifecycle(initialValue = "8888").value,
        konomiIp = repository.konomiIp.collectAsStateWithLifecycle(initialValue = "").value,
        konomiPort = repository.konomiPort.collectAsStateWithLifecycle(initialValue = "7000").value,
        mirakurunIp = repository.mirakurunIp.collectAsStateWithLifecycle(initialValue = "").value,
        mirakurunPort = repository.mirakurunPort.collectAsStateWithLifecycle(initialValue = "40772").value,
        preferredSource = repository.preferredStreamSource.collectAsStateWithLifecycle(initialValue = "KONOMITV").value,
        commentSpeed = repository.commentSpeed.collectAsStateWithLifecycle(initialValue = "1.0").value,
        commentFontSize = repository.commentFontSize.collectAsStateWithLifecycle(initialValue = "1.0").value,
        commentOpacity = repository.commentOpacity.collectAsStateWithLifecycle(initialValue = "1.0").value,
        commentMaxLines = repository.commentMaxLines.collectAsStateWithLifecycle(initialValue = "0").value,
        commentDefaultDisplay = repository.commentDefaultDisplay.collectAsStateWithLifecycle(initialValue = "ON").value,
        commentEngine = repository.commentEngine.collectAsStateWithLifecycle(initialValue = "DFM_HARDWARE").value,
        commentWordCounter = repository.commentWordCounter.collectAsStateWithLifecycle(initialValue = "ON").value,
        liveQuality = repository.liveQuality.collectAsStateWithLifecycle(initialValue = "1080p-60fps").value,
        videoQuality = repository.videoQuality.collectAsStateWithLifecycle(initialValue = "1080p-60fps").value,
        liveSubtitleDefault = repository.liveSubtitleDefault.collectAsStateWithLifecycle(initialValue = "ON").value,
        videoSubtitleDefault = repository.videoSubtitleDefault.collectAsStateWithLifecycle(initialValue = "ON").value,
        subtitleFont = repository.subtitleFont.collectAsStateWithLifecycle(initialValue = "default").value,
        subtitleCommentLayer = repository.subtitleCommentLayer.collectAsStateWithLifecycle(initialValue = "CommentOnTop").value,
        audioOutputMode = repository.audioOutputMode.collectAsStateWithLifecycle(initialValue = "DOWNMIX").value,
        labAllowMirakurunDual = repository.labAllowMirakurunDual.collectAsStateWithLifecycle(initialValue = "OFF").value,
        postRecordingBatchList = batchList,
        geminiApiKey = repository.geminiApiKey.collectAsStateWithLifecycle(initialValue = "").value,
        enableAiNormalization = repository.enableAiNormalization.collectAsStateWithLifecycle(initialValue = "OFF").value,
        pickupGenre = repository.homePickupGenre.collectAsStateWithLifecycle(initialValue = "アニメ").value,
        excludePaid = repository.excludePaidBroadcasts.collectAsStateWithLifecycle(initialValue = "OFF").value,
        lateNightWatchMode = repository.lateNightWatchMode.collectAsStateWithLifecycle(initialValue = "OFF").value,
        spoilerBlurEnabled = repository.spoilerBlurEnabled.collectAsStateWithLifecycle(initialValue = "OFF").value,
        jikkyoFestivalAlert = repository.jikkyoFestivalAlert.collectAsStateWithLifecycle(initialValue = "OFF").value,
        cmPanicZapEnabled = repository.cmPanicZapEnabled.collectAsStateWithLifecycle(initialValue = "OFF").value,
        randomGachaEnabled = repository.randomGachaEnabled.collectAsStateWithLifecycle(initialValue = "ON").value,
        pickupTime = repository.homePickupTime.collectAsStateWithLifecycle(initialValue = "自動").value,
        homeSectionVisibility = repository.homeSectionVisibility.collectAsStateWithLifecycle(initialValue = HomeSectionVisibility()).value,
        startupTab = repository.startupTab.collectAsStateWithLifecycle(initialValue = "ホーム").value,
        startupFocusTarget = repository.startupFocusTarget.collectAsStateWithLifecycle(initialValue = StartupFocusTarget.SIDEBAR).value,
        startupChannel = repository.startupChannel.collectAsStateWithLifecycle(initialValue = "OFF").value,
        playerClockMode = repository.playerClockMode.collectAsStateWithLifecycle(initialValue = PlayerClockMode.ALWAYS_ON).value,
        showLiveProgramTransitionTitle = repository.showLiveProgramTransitionTitle.collectAsStateWithLifecycle(initialValue = true).value,
        timeFormat = repository.timeFormat.collectAsStateWithLifecycle(initialValue = "24H").value,
        currentThemeName = repository.appTheme.collectAsStateWithLifecycle(initialValue = "MONOTONE").value,
        defaultRecordListView = repository.defaultRecordListView.collectAsStateWithLifecycle(initialValue = "LIST").value,
        hideSubChannels = repository.hideSubChannels.collectAsStateWithLifecycle(initialValue = false).value,
        showBangumiChineseInfo = repository.showBangumiChineseInfo.collectAsStateWithLifecycle(
            initialValue = SettingsRepository.defaultShowBangumiChineseInfo(),
        ).value,
        tifHideEmptyInputs = repository.tifHideEmptyInputs.collectAsStateWithLifecycle(initialValue = true).value,
        tifShowTunerInputs = repository.tifShowTunerInputs.collectAsStateWithLifecycle(initialValue = false).value,
        tifIntegrationEnabled = repository.tifIntegrationEnabled.collectAsStateWithLifecycle(initialValue = true).value,
        tifNoSignalStyle = repository.tifNoSignalStyle.collectAsStateWithLifecycle(initialValue = TifNoSignalStyle.BANNER).value,
        tifNoSignalAccentColor = repository.tifNoSignalAccentColor.collectAsStateWithLifecycle(initialValue = TifNoSignalAccentColor.RANDOM).value,
        deepTvFeatures = repository.deepTvFeatureSettings.collectAsStateWithLifecycle(initialValue = DeepTvFeatureSettings()).value,
        dataBroadcasting = repository.dataBroadcastingSettings.collectAsStateWithLifecycle(initialValue = DataBroadcastingSettings()).value,
        hideLauncherAppLabels = repository.hideLauncherAppLabels.collectAsStateWithLifecycle(initialValue = false).value,
        hideAppsTab = repository.hideAppsTab.collectAsStateWithLifecycle(initialValue = false).value,
        launcherAppColumns = repository.launcherAppColumns.collectAsStateWithLifecycle(initialValue = "AUTO").value,
        uiSoundEffectsMode = repository.uiSoundEffectsMode.collectAsStateWithLifecycle(
            initialValue = com.beeregg2001.komorebi.common.UiSoundEffectMode.OFF,
        ).value,
        focusScrollMode = repository.focusScrollMode.collectAsStateWithLifecycle(
            initialValue = com.beeregg2001.komorebi.data.FocusScrollMode.SAFE_MARGIN,
        ).value,
        edcbRecordPlayMethod = repository.edcbRecordPlayMethod.collectAsStateWithLifecycle(initialValue = "DIRECT").value,
        smbServerList = smbList,
        epgColumnCount = repository.epgColumnCount.collectAsStateWithLifecycle(initialValue = "7").value,
        epgFontSizeScale = repository.epgFontSizeScale.collectAsStateWithLifecycle(initialValue = "1.0").value,
        epgVisibleHours = repository.epgVisibleHours.collectAsStateWithLifecycle(initialValue = "6").value,
        jellyfinEnabled = repository.jellyfinEnabled.collectAsStateWithLifecycle(initialValue = false).value,
        jellyfinUrl = repository.jellyfinUrl.collectAsStateWithLifecycle(initialValue = "").value,
        jellyfinUsername = repository.jellyfinUsername.collectAsStateWithLifecycle(initialValue = "").value,
        jellyfinUserId = repository.jellyfinUserId.collectAsStateWithLifecycle(initialValue = "").value,
        jellyfinAccessToken = repository.jellyfinAccessToken.collectAsStateWithLifecycle(initialValue = "").value,
        jellyfinDeviceId = repository.jellyfinDeviceId.collectAsStateWithLifecycle(initialValue = "").value,
        trustLocalSelfSignedCerts = repository.trustLocalSelfSignedCerts.collectAsStateWithLifecycle(initialValue = false).value,
    )
}
