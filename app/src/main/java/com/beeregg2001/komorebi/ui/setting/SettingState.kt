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

    val batchListJson = repository.postRecordingBatchList.collectAsState(initial = "[]").value
    val batchList = remember(batchListJson) {
        try {
            val type = object : TypeToken<List<PostRecordingBatch>>() {}.type
            gson.fromJson<List<PostRecordingBatch>>(batchListJson, type) ?: emptyList()
        } catch (e: Exception) {
            emptyList()
        }
    }

    val smbListJson = repository.smbServerList.collectAsState(initial = "[]").value
    val smbList = remember(smbListJson) {
        try {
            val type = object : TypeToken<List<SmbServer>>() {}.type
            gson.fromJson<List<SmbServer>>(smbListJson, type) ?: emptyList()
        } catch (e: Exception) {
            emptyList()
        }
    }

    return SettingPreferences(
        backendType = repository.backendType.collectAsState(initial = "KONOMITV").value,
        edcbIp = repository.edcbIp.collectAsState(initial = "").value,
        edcbPort = repository.edcbPort.collectAsState(initial = "4510").value,
        edcbHttpPort = repository.edcbHttpPort.collectAsState(initial = "5510").value,
        epgStationIp = repository.epgStationIp.collectAsState(initial = "").value,
        epgStationPort = repository.epgStationPort.collectAsState(initial = "8888").value,
        konomiIp = repository.konomiIp.collectAsState(initial = "").value,
        konomiPort = repository.konomiPort.collectAsState(initial = "7000").value,
        mirakurunIp = repository.mirakurunIp.collectAsState(initial = "").value,
        mirakurunPort = repository.mirakurunPort.collectAsState(initial = "40772").value,
        preferredSource = repository.preferredStreamSource.collectAsState(initial = "KONOMITV").value,
        commentSpeed = repository.commentSpeed.collectAsState(initial = "1.0").value,
        commentFontSize = repository.commentFontSize.collectAsState(initial = "1.0").value,
        commentOpacity = repository.commentOpacity.collectAsState(initial = "1.0").value,
        commentMaxLines = repository.commentMaxLines.collectAsState(initial = "0").value,
        commentDefaultDisplay = repository.commentDefaultDisplay.collectAsState(initial = "ON").value,
        commentEngine = repository.commentEngine.collectAsState(initial = "DFM_HARDWARE").value,
        commentWordCounter = repository.commentWordCounter.collectAsState(initial = "ON").value,
        liveQuality = repository.liveQuality.collectAsState(initial = "1080p-60fps").value,
        videoQuality = repository.videoQuality.collectAsState(initial = "1080p-60fps").value,
        liveSubtitleDefault = repository.liveSubtitleDefault.collectAsState(initial = "ON").value,
        videoSubtitleDefault = repository.videoSubtitleDefault.collectAsState(initial = "ON").value,
        subtitleFont = repository.subtitleFont.collectAsState(initial = "default").value,
        subtitleCommentLayer = repository.subtitleCommentLayer.collectAsState(initial = "CommentOnTop").value,
        audioOutputMode = repository.audioOutputMode.collectAsState(initial = "DOWNMIX").value,
        labAllowMirakurunDual = repository.labAllowMirakurunDual.collectAsState(initial = "OFF").value,
        postRecordingBatchList = batchList,
        geminiApiKey = repository.geminiApiKey.collectAsState(initial = "").value,
        enableAiNormalization = repository.enableAiNormalization.collectAsState(initial = "OFF").value,
        pickupGenre = repository.homePickupGenre.collectAsState(initial = "アニメ").value,
        excludePaid = repository.excludePaidBroadcasts.collectAsState(initial = "OFF").value,
        lateNightWatchMode = repository.lateNightWatchMode.collectAsState(initial = "OFF").value,
        spoilerBlurEnabled = repository.spoilerBlurEnabled.collectAsState(initial = "OFF").value,
        jikkyoFestivalAlert = repository.jikkyoFestivalAlert.collectAsState(initial = "OFF").value,
        cmPanicZapEnabled = repository.cmPanicZapEnabled.collectAsState(initial = "OFF").value,
        randomGachaEnabled = repository.randomGachaEnabled.collectAsState(initial = "ON").value,
        pickupTime = repository.homePickupTime.collectAsState(initial = "自動").value,
        homeSectionVisibility = repository.homeSectionVisibility.collectAsState(initial = HomeSectionVisibility()).value,
        startupTab = repository.startupTab.collectAsState(initial = "ホーム").value,
        startupFocusTarget = repository.startupFocusTarget.collectAsState(initial = StartupFocusTarget.SIDEBAR).value,
        startupChannel = repository.startupChannel.collectAsState(initial = "OFF").value,
        playerClockMode = repository.playerClockMode.collectAsState(initial = PlayerClockMode.ALWAYS_ON).value,
        showLiveProgramTransitionTitle = repository.showLiveProgramTransitionTitle.collectAsState(initial = true).value,
        timeFormat = repository.timeFormat.collectAsState(initial = "24H").value,
        currentThemeName = repository.appTheme.collectAsState(initial = "MONOTONE").value,
        defaultRecordListView = repository.defaultRecordListView.collectAsState(initial = "LIST").value,
        hideSubChannels = repository.hideSubChannels.collectAsState(initial = false).value,
        showBangumiChineseInfo = repository.showBangumiChineseInfo.collectAsState(
            initial = SettingsRepository.defaultShowBangumiChineseInfo(),
        ).value,
        tifHideEmptyInputs = repository.tifHideEmptyInputs.collectAsState(initial = true).value,
        tifShowTunerInputs = repository.tifShowTunerInputs.collectAsState(initial = false).value,
        tifIntegrationEnabled = repository.tifIntegrationEnabled.collectAsState(initial = true).value,
        tifNoSignalStyle = repository.tifNoSignalStyle.collectAsState(initial = TifNoSignalStyle.BANNER).value,
        tifNoSignalAccentColor = repository.tifNoSignalAccentColor.collectAsState(initial = TifNoSignalAccentColor.RANDOM).value,
        deepTvFeatures = repository.deepTvFeatureSettings.collectAsState(initial = DeepTvFeatureSettings()).value,
        dataBroadcasting = repository.dataBroadcastingSettings.collectAsState(initial = DataBroadcastingSettings()).value,
        hideLauncherAppLabels = repository.hideLauncherAppLabels.collectAsState(initial = false).value,
        hideAppsTab = repository.hideAppsTab.collectAsState(initial = false).value,
        launcherAppColumns = repository.launcherAppColumns.collectAsState(initial = "AUTO").value,
        uiSoundEffectsMode = repository.uiSoundEffectsMode.collectAsState(
            initial = com.beeregg2001.komorebi.common.UiSoundEffectMode.OFF,
        ).value,
        focusScrollMode = repository.focusScrollMode.collectAsState(
            initial = com.beeregg2001.komorebi.data.FocusScrollMode.SAFE_MARGIN,
        ).value,
        edcbRecordPlayMethod = repository.edcbRecordPlayMethod.collectAsState(initial = "DIRECT").value,
        smbServerList = smbList,
        epgColumnCount = repository.epgColumnCount.collectAsState(initial = "7").value,
        epgFontSizeScale = repository.epgFontSizeScale.collectAsState(initial = "1.0").value,
        epgVisibleHours = repository.epgVisibleHours.collectAsState(initial = "6").value,
        jellyfinEnabled = repository.jellyfinEnabled.collectAsState(initial = false).value,
        jellyfinUrl = repository.jellyfinUrl.collectAsState(initial = "").value,
        jellyfinUsername = repository.jellyfinUsername.collectAsState(initial = "").value,
        jellyfinUserId = repository.jellyfinUserId.collectAsState(initial = "").value,
        jellyfinAccessToken = repository.jellyfinAccessToken.collectAsState(initial = "").value,
        jellyfinDeviceId = repository.jellyfinDeviceId.collectAsState(initial = "").value,
        trustLocalSelfSignedCerts = repository.trustLocalSelfSignedCerts.collectAsState(initial = false).value,
    )
}
