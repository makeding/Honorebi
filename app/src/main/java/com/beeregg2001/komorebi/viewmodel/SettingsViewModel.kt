package com.beeregg2001.komorebi.viewmodel

import moe.huggy.honorebi.viewmodel.CommentParameter
import moe.huggy.honorebi.viewmodel.SettingsActions
import moe.huggy.honorebi.device.isTelevisionDevice
import com.beeregg2001.komorebi.data.smb.SmbServer
import com.beeregg2001.komorebi.R
import com.beeregg2001.komorebi.BuildConfig
import com.beeregg2001.komorebi.data.DeepTvFeature
import com.beeregg2001.komorebi.data.DeepTvFeatureSettings
import com.beeregg2001.komorebi.data.PlayerClockMode
import com.beeregg2001.komorebi.data.StartupFocusTarget
import com.beeregg2001.komorebi.data.TifIntegrationPolicy
import com.beeregg2001.komorebi.data.TifNoSignalStyle
import com.beeregg2001.komorebi.data.repository.tif.TifInput

import android.content.Context
import android.util.Log
import androidx.annotation.Keep
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import coil.imageLoader
import com.beeregg2001.komorebi.data.ConnectionHeaderProfiles
import com.beeregg2001.komorebi.data.resolve
import com.beeregg2001.komorebi.data.network.HeaderProfileBackends
import com.beeregg2001.komorebi.data.network.HeaderProfileBackend
import com.beeregg2001.komorebi.data.network.HeaderProfileConfiguration
import com.beeregg2001.komorebi.data.network.HeaderProfileSettings
import com.beeregg2001.komorebi.data.network.HeaderProfileTarget
import com.beeregg2001.komorebi.data.ConnectionSourcePolicy
import com.beeregg2001.komorebi.data.ConnectionSourceSettings
import com.beeregg2001.komorebi.data.JellyfinSettingsSnapshot
import com.beeregg2001.komorebi.data.SettingsRepository
import com.beeregg2001.komorebi.data.repository.jellyfin.JellyfinAuthService
import com.beeregg2001.komorebi.data.recordCacheIdentity
import com.beeregg2001.komorebi.util.SharedGson
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import com.google.gson.reflect.TypeToken
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject
import dagger.hilt.android.qualifiers.ApplicationContext
import com.beeregg2001.komorebi.data.auth.honomiDeviceName
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.asStateFlow
import com.beeregg2001.komorebi.setup.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import javax.inject.Named
import com.beeregg2001.komorebi.data.local.AppDatabase
import com.beeregg2001.komorebi.data.sync.RecordSyncEngine
import com.beeregg2001.komorebi.data.model.StreamQuality
import com.beeregg2001.komorebi.data.model.StreamSource
import com.beeregg2001.komorebi.data.model.CmSkipMode
import com.beeregg2001.komorebi.data.repository.CacheManager
import com.beeregg2001.komorebi.media.playback.PlaybackQualityCatalog
import com.beeregg2001.komorebi.util.AppUpdater
import com.beeregg2001.komorebi.util.UpdateState
import com.beeregg2001.komorebi.data.auth.HonomiAuthRepository
import com.beeregg2001.komorebi.data.auth.HonomiSession
import com.beeregg2001.komorebi.data.model.DeviceAuthRequest

@Keep
data class PostRecordingBatch(
    val name: String,
    val path: String
)

data class StartupSettingsSnapshot(
    val startupTab: String,
    val startupChannel: String,
    val hideAppsTab: Boolean,
    val startupFocusTarget: StartupFocusTarget = StartupFocusTarget.SIDEBAR,
)

@HiltViewModel
class SettingsViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val settingsRepository: SettingsRepository,
    private val syncEngine: RecordSyncEngine,
    private val db: AppDatabase,
    private val honomiAuthRepository: dagger.Lazy<HonomiAuthRepository>,
    private val playbackQualityCatalog: PlaybackQualityCatalog,
    private val cacheManager: CacheManager,
    private val appUpdater: AppUpdater,
    val honoLinkInstaller: moe.huggy.honorebi.data.honolink.HonoLinkInstaller,
    val nhkExclusionRepository: com.beeregg2001.komorebi.data.repository.NHKExclusionRepository,
    private val smbWatchHistoryStore: com.beeregg2001.komorebi.data.repository.SmbWatchHistoryStore,
    private val profileRepository: com.beeregg2001.komorebi.data.profile.ProfileRepository,
    private val profileSessionCoordinator: com.beeregg2001.komorebi.data.profile.ProfileSessionCoordinator,
    @Named("access") private val accessOkHttpClient: OkHttpClient,
) : ViewModel() {

    internal val honoLinkState get() = moe.huggy.honorebi.data.honolink.HonoLinkRoute.state
    internal val honoLink get() = moe.huggy.honorebi.data.honolink.HonoLinkRoute.honomiClient
    internal val jellyfinHonoLink get() = moe.huggy.honorebi.data.honolink.HonoLinkRoute.jellyfinClient

    internal val actions = SettingsActions(settingsRepository)
    internal val cloudflareAccessConfiguration get() = settingsRepository.cloudflareAccessConfiguration
    internal val autoKaraokeMode get() = settingsRepository.jellyfinAudioAutoKaraokeMode
    internal val castAccessMode get() = settingsRepository.castAccessMode

    val nhkExclusionState = nhkExclusionRepository.state
    val smbWatchHistory = smbWatchHistoryStore.historyFlow
    val updateState: StateFlow<UpdateState> = appUpdater.updateState

    fun saveSmbWatchProgress(
        item: com.beeregg2001.komorebi.data.smb.SmbItem,
        positionMs: Long,
        durationMs: Long,
        thumbnailPath: String? = null,
    ) {
        smbWatchHistoryStore.saveProgress(item, positionMs, durationMs, thumbnailPath)
    }

    fun updateSmbThumbnail(path: String, thumbnailPath: String) {
        smbWatchHistoryStore.updateThumbnail(path, thumbnailPath)
    }

    fun smbResumePositionMs(path: String): Long =
        smbWatchHistoryStore.resumePositionMs(path)

    fun isSmbHistoryDisabled(path: String): Boolean =
        smbWatchHistoryStore.isHistoryDisabledForPath(path)

    fun checkForUpdates() {
        viewModelScope.launch {
            appUpdater.checkForUpdates(settingsRepository.receiveBetaUpdates.first(), userInitiated = true)
        }
    }

    suspend fun checkForUpdatesAutomatically(): Boolean =
        appUpdater.checkForUpdates(settingsRepository.receiveBetaUpdates.first())

    fun startUpdateDownload(apkUrl: String) {
        viewModelScope.launch {
            appUpdater.downloadAndInstallUpdate(apkUrl)
        }
    }

    fun dismissUpdate() {
        appUpdater.resetState()
    }

    fun setNHKExclusionMode(mode: com.beeregg2001.komorebi.data.model.NHKExclusionMode) {
        viewModelScope.launch { nhkExclusionRepository.setMode(mode) }
    }

    private val gson get() = SharedGson.instance
    private val connectionUpdateMutex = Mutex()
    internal val screensaverImageStore = ScreensaverImageStore(context, settingsRepository)
    internal val jellyfinAuthService = JellyfinAuthService(
        context = context,
        settingsRepository = settingsRepository,
        accessOkHttpClient = accessOkHttpClient,
    )

    private val _dynamicQualities = MutableStateFlow<Pair<String, List<StreamQuality>>?>(null)
    private val _dataRefreshRevision = MutableStateFlow(0)
    val dataRefreshRevision: StateFlow<Int> = _dataRefreshRevision.asStateFlow()
    val honomiSession: StateFlow<HonomiSession?> by lazy { honomiAuthRepository.get().session }
    val expiredSessions = settingsRepository.expiredSessions
    val jellyfinSessionSettings = settingsRepository.jellyfinSettings
    fun dismissExpiredJellyfinSession() { viewModelScope.launch { settingsRepository.dismissJellyfinSessionExpired() } }
    fun dismissExpiredHonomiSession() { viewModelScope.launch { settingsRepository.setHonomiSessionExpired(false) } }
    private val _honomiLoginInProgress = MutableStateFlow(false)
    val honomiLoginInProgress: StateFlow<Boolean> = _honomiLoginInProgress

    val availableQualities: StateFlow<List<StreamQuality>> = combine(
        _dynamicQualities,
        settingsRepository.availableStreamQualities,
        settingsRepository.backendType,
        settingsRepository.liveQuality,
        settingsRepository.videoQuality
    ) { dynamicList, json, backend, currentLive, currentVideo ->
        playbackQualityCatalog.settings(
            backend = backend,
            cachedJson = json,
            selectedLiveQuality = currentLive,
            selectedVideoQuality = currentVideo,
            dynamicQualities = dynamicList?.takeIf { it.first == backend }?.second,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), StreamQuality.DEFAULT_QUALITIES)

    val totalRecordCount: StateFlow<Int> = db.recordedProgramDao().getTotalCountFlow()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)

    val lastSyncedAt: StateFlow<Long> = db.syncMetaDao().getSyncMetaFlow()
        .map { it?.lastSyncedAt ?: 0L }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0L)

    suspend fun createHonomiPairing(): Result<DeviceAuthRequest> {
        _honomiLoginInProgress.value = true
        return try {
            honomiAuthRepository.get().createPairing(context.honomiDeviceName())
        } finally {
            _honomiLoginInProgress.value = false
        }
    }

    suspend fun pollHonomiPairing(pairing: DeviceAuthRequest): Result<HonomiSession?> {
        return honomiAuthRepository.get().pollPairing(pairing).onSuccess { session ->
            if (session != null) profileSessionCoordinator.launchWatchHistorySync()
        }
    }

    fun logoutHonomi() {
        viewModelScope.launch {
            val auth = honomiAuthRepository.get()
            val session = auth.logout() ?: return@launch
            auth.revokeLogin(session, accessOkHttpClient)
        }
    }

    val mobileCapabilities = settingsRepository.mobileCapabilities
    val configuredBackend = settingsRepository.backendType
    val backendType: StateFlow<String> = configuredBackend.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        "KONOMITV"
    )
    val edcbIp: StateFlow<String> =
        settingsRepository.edcbIp.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), "")
    val edcbPort: StateFlow<String> = settingsRepository.edcbPort.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        "4510"
    )
    val edcbRecordPlayMethod: StateFlow<String> = settingsRepository.edcbRecordPlayMethod.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        "API"
    )
    val epgStationIp: StateFlow<String> = settingsRepository.epgStationIp.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        ""
    )
    val epgStationPort: StateFlow<String> = settingsRepository.epgStationPort.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        "8888"
    )
    val mirakurunIp: StateFlow<String> = settingsRepository.mirakurunIp.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        ""
    )
    val mirakurunPort: StateFlow<String> = settingsRepository.mirakurunPort.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        ""
    )
    val konomiIp: StateFlow<String> = settingsRepository.konomiIp.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        "https://192-168-xxx-xxx.local.konomi.tv"
    )
    val konomiPort: StateFlow<String> = settingsRepository.konomiPort.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        "7000"
    )
    val commentSpeed: StateFlow<String> = settingsRepository.commentSpeed.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        "1.0"
    )
    val commentFontSize: StateFlow<String> = settingsRepository.commentFontSize.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        "1.0"
    )
    val commentOpacity: StateFlow<String> = settingsRepository.commentOpacity.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        "1.0"
    )
    val commentMaxLines: StateFlow<String> = settingsRepository.commentMaxLines.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        "0"
    )
    val commentDefaultDisplay: StateFlow<String> = settingsRepository.commentDefaultDisplay.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        "ON"
    )
    val commentEngine: StateFlow<String> = settingsRepository.commentEngine.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        "DFM_HARDWARE"
    )
    val commentWordCounter: StateFlow<String> = settingsRepository.commentWordCounter.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        "ON"
    )
    val liveQuality: StateFlow<String> = settingsRepository.liveQuality.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        "1080p-60fps"
    )
    val videoQuality: StateFlow<String> = settingsRepository.videoQuality.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        "1080p-60fps"
    )
    val liveQualityCellular: StateFlow<String> = settingsRepository.liveQualityCellular.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        "540p"
    )
    val videoQualityCellular: StateFlow<String> = settingsRepository.videoQualityCellular.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        "540p"
    )
    val liveSubtitleDefault: StateFlow<String> = settingsRepository.liveSubtitleDefault.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        "ON"
    )
    val videoSubtitleDefault: StateFlow<String> = settingsRepository.videoSubtitleDefault.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        "ON"
    )
    val subtitleFont: StateFlow<String> = settingsRepository.subtitleFont.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        "default"
    )
    val videoPlaybackSpeed: StateFlow<String> = settingsRepository.videoPlaybackSpeed.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        "1.0"
    )
    val smbSubtitleEnabled: StateFlow<String> = settingsRepository.smbSubtitleEnabled.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        "OFF"
    )
    val smbSubtitleStyle: StateFlow<String> = settingsRepository.smbSubtitleStyle.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        "OUTLINE"
    )
    val smbSubtitleSize: StateFlow<String> = settingsRepository.smbSubtitleSize.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        "MEDIUM"
    )
    val smbTitleMode: StateFlow<String> = settingsRepository.smbTitleMode.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        "FRIENDLY"
    )
    val subtitleCommentLayer: StateFlow<String> = settingsRepository.subtitleCommentLayer.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        "CommentOnTop"
    )
    val audioOutputMode: StateFlow<String> = settingsRepository.audioOutputMode.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        "DOWNMIX"
    )
    val playerUiMode: StateFlow<String> = settingsRepository.playerUiMode.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        "CLASSIC"
    )
    val autoCmSkip: StateFlow<String> = settingsRepository.autoCmSkip.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        "OFF"
    )
    val recordedSeekStepSeconds: StateFlow<Int> = settingsRepository.recordedSeekStepSeconds.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        30
    )
    val preferOriginalMpegTs: StateFlow<String> = settingsRepository.preferOriginalMpegTs.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        "OFF"
    )
    val labAllowMirakurunDual: StateFlow<String> = settingsRepository.labAllowMirakurunDual.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        "OFF"
    )
    val startupChannel: StateFlow<String> = settingsRepository.startupChannel.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        "OFF"
    )
    val playerClockMode = settingsRepository.playerClockMode.stateIn(
        viewModelScope, SharingStarted.WhileSubscribed(5000), PlayerClockMode.ALWAYS_ON
    )
    val showLiveProgramTransitionTitle: StateFlow<Boolean> =
        settingsRepository.showLiveProgramTransitionTitle.stateIn(
            viewModelScope, SharingStarted.WhileSubscribed(5000), true
        )
    val dataBroadcastingSettings = settingsRepository.dataBroadcastingSettings.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        com.beeregg2001.komorebi.data.DataBroadcastingSettings()
    )
    val timeFormat: StateFlow<String> = settingsRepository.timeFormat.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        "24H"
    )
    val startupTab: StateFlow<String> = settingsRepository.startupTab.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        "ホーム"
    )
    val startupFocusTarget: StateFlow<StartupFocusTarget> = settingsRepository.startupFocusTarget.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        StartupFocusTarget.SIDEBAR
    )
    val appTheme: StateFlow<String> = settingsRepository.appTheme.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        "MONOTONE"
    )
    val receiveBetaUpdates: StateFlow<Boolean> = settingsRepository.receiveBetaUpdates.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        false
    )
    val debugMenuEnabled: StateFlow<Boolean> = settingsRepository.debugMenuEnabled.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        false
    )
    val playerDrmEnabled: StateFlow<Boolean> = settingsRepository.playerDrmEnabled.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        false
    )
    private val tifSupported = MutableStateFlow(true)
    val tifIntegrationEnabled: StateFlow<Boolean> = settingsRepository.tifIntegrationEnabled.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        true
    )
    val tifIntegrationActive: StateFlow<Boolean> = combine(
        backendType,
        tifIntegrationEnabled,
        tifSupported,
    ) { backend, enabled, supported ->
        TifIntegrationPolicy.isActive(backend, enabled, supported)
    }.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        true
    )
    val tifShowTunerInputs: StateFlow<Boolean> = settingsRepository.tifShowTunerInputs.stateIn(
        viewModelScope, SharingStarted.WhileSubscribed(5000), false
    )
    val tifHideEmptyInputs: StateFlow<Boolean> = settingsRepository.tifHideEmptyInputs.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        true
    )
    val tifNoSignalStyle: StateFlow<TifNoSignalStyle> = settingsRepository.tifNoSignalStyle.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        TifNoSignalStyle.BANNER
    )
    val tifNoSignalAccentColor: StateFlow<com.beeregg2001.komorebi.data.TifNoSignalAccentColor> =
        settingsRepository.tifNoSignalAccentColor.stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(5000),
            com.beeregg2001.komorebi.data.TifNoSignalAccentColor.RANDOM
        )
    val deepTvFeatureSettings: StateFlow<DeepTvFeatureSettings> = settingsRepository.deepTvFeatureSettings.stateIn(
        viewModelScope,
        SharingStarted.Eagerly,
        DeepTvFeatureSettings(),
    )
    val remoteVolumeControlMode: StateFlow<com.beeregg2001.komorebi.data.remote.RemoteVolumeControlMode> =
        settingsRepository.remoteVolumeControlMode.stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(5000),
            com.beeregg2001.komorebi.data.remote.RemoteVolumeControlMode.DIRECT,
        )
    val isSettingsInitialized: StateFlow<Boolean> = settingsRepository.isInitialized.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        true
    )

    data class AccountRecoveryState(
        val isPending: Boolean = false,
        val userName: String? = null,
        val connectionLabels: List<String> = emptyList(),
        val isApplying: Boolean = false,
    )

    private val isApplyingAccountRecovery = MutableStateFlow(false)

    val accountRecoveryState: StateFlow<AccountRecoveryState> = combine(
        settingsRepository.isPendingAccountRecovery,
        isApplyingAccountRecovery,
    ) { isPending, isApplying ->
        if (!isPending) {
            AccountRecoveryState(isPending = false)
        } else {
            val summary = settingsRepository.readRecoverableAccountSummary()
            AccountRecoveryState(
                isPending = true,
                userName = summary.userName,
                connectionLabels = summary.connectionLabels,
                isApplying = isApplying,
            )
        }
    }.stateIn(
        viewModelScope,
        SharingStarted.Eagerly,
        AccountRecoveryState(isPending = false),
    )

    fun importSavedAccountAndSettings() {
        if (isApplyingAccountRecovery.value) return
        viewModelScope.launch {
            isApplyingAccountRecovery.value = true
            try {
                settingsRepository.restoreFromSystemAccount()
                honomiAuthRepository.get().reloadFromStore()
            } finally {
                isApplyingAccountRecovery.value = false
            }
        }
    }

    fun startFreshFromAccountRecovery() {
        if (isApplyingAccountRecovery.value) return
        viewModelScope.launch {
            isApplyingAccountRecovery.value = true
            try {
                honomiAuthRepository.get().logout()
                settingsRepository.discardSystemAccountAndStartFresh()
            } finally {
                isApplyingAccountRecovery.value = false
            }
        }
    }

    sealed interface UpgradeCheckState {
        data object Loading : UpgradeCheckState
        data class Ready(
            val lastSeenVersionCode: Int?,
            val isSettingsInitialized: Boolean,
        ) : UpgradeCheckState
    }

    val upgradeCheckState: StateFlow<UpgradeCheckState> = combine(
        settingsRepository.lastSeenVersionCode,
        settingsRepository.isInitialized,
    ) { lastSeen, initialized ->
        UpgradeCheckState.Ready(
            lastSeenVersionCode = lastSeen,
            isSettingsInitialized = initialized,
        )
    }.stateIn(
        viewModelScope,
        SharingStarted.Eagerly,
        UpgradeCheckState.Loading,
    )

    fun markVersionUpgradeSeen(versionCode: Int = BuildConfig.VERSION_CODE) {
        viewModelScope.launch {
            settingsRepository.updateLastSeenVersionCode(versionCode)
        }
    }
    val screensaverEnabled: StateFlow<Boolean> = settingsRepository.screensaverEnabled.stateIn(
        viewModelScope, SharingStarted.WhileSubscribed(5000), false
    )
    val screensaverTimeoutMinutes: StateFlow<Int> = settingsRepository.screensaverTimeoutMinutes.stateIn(
        viewModelScope, SharingStarted.WhileSubscribed(5000), 5
    )
    val screensaverPlayerTimeoutMinutes: StateFlow<Int> = settingsRepository.screensaverPlayerTimeoutMinutes.stateIn(
        viewModelScope, SharingStarted.WhileSubscribed(5000), 10
    )
    val screensaverPlayerStyle: StateFlow<String> = settingsRepository.screensaverPlayerStyle.stateIn(
        viewModelScope, SharingStarted.WhileSubscribed(5000), "SLIDESHOW"
    )
    val playerEndSleepMinutes: StateFlow<Int> = settingsRepository.playerEndSleepMinutes.stateIn(
        viewModelScope, SharingStarted.WhileSubscribed(5000), 60
    )
    val screensaverSleepMinutes: StateFlow<Int> = settingsRepository.screensaverSleepMinutes.stateIn(
        viewModelScope, SharingStarted.WhileSubscribed(5000), 0
    )
    val noSignalAllowSleep: StateFlow<Boolean> = settingsRepository.noSignalAllowSleep.stateIn(
        viewModelScope, SharingStarted.WhileSubscribed(5000), false
    )
    val screensaverIntervalSeconds: StateFlow<Int> = settingsRepository.screensaverIntervalSeconds.stateIn(
        viewModelScope, SharingStarted.WhileSubscribed(5000), 30
    )
    val screensaverTransition: StateFlow<String> = settingsRepository.screensaverTransition.stateIn(
        viewModelScope, SharingStarted.WhileSubscribed(5000), "FADE"
    )
    val screensaverImageUris: StateFlow<List<String>> = settingsRepository.screensaverImageUris
        .map { json -> runCatching { gson.fromJson(json, Array<String>::class.java)?.toList().orEmpty() }.getOrDefault(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val screensaverShowUpcoming: StateFlow<Boolean> = settingsRepository.screensaverShowUpcoming.stateIn(
        viewModelScope, SharingStarted.WhileSubscribed(5000), false
    )

    fun setScreensaverEnabled(enabled: Boolean) = viewModelScope.launch(Dispatchers.IO) {
        settingsRepository.saveBoolean(SettingsRepository.SCREENSAVER_ENABLED, enabled)
    }

    fun setScreensaverTimeoutMinutes(minutes: Int) = viewModelScope.launch(Dispatchers.IO) {
        settingsRepository.saveInt(SettingsRepository.SCREENSAVER_TIMEOUT_MINUTES, minutes)
    }

    fun setScreensaverPlayerTimeoutMinutes(minutes: Int) = viewModelScope.launch(Dispatchers.IO) {
        settingsRepository.saveInt(SettingsRepository.SCREENSAVER_PLAYER_TIMEOUT_MINUTES, minutes)
    }

    fun setScreensaverPlayerStyle(style: String) = viewModelScope.launch(Dispatchers.IO) {
        settingsRepository.saveString(SettingsRepository.SCREENSAVER_PLAYER_STYLE, style)
    }

    fun setPlayerEndSleepMinutes(minutes: Int) = viewModelScope.launch(Dispatchers.IO) {
        settingsRepository.saveInt(SettingsRepository.PLAYER_END_SLEEP_MINUTES, minutes)
    }

    fun setScreensaverSleepMinutes(minutes: Int) = viewModelScope.launch(Dispatchers.IO) {
        settingsRepository.saveInt(SettingsRepository.SCREENSAVER_SLEEP_MINUTES, minutes)
    }

    fun setNoSignalAllowSleep(enabled: Boolean) = viewModelScope.launch(Dispatchers.IO) {
        settingsRepository.saveBoolean(SettingsRepository.NO_SIGNAL_ALLOW_SLEEP, enabled)
    }

    fun setScreensaverIntervalSeconds(seconds: Int) = viewModelScope.launch(Dispatchers.IO) {
        settingsRepository.saveInt(SettingsRepository.SCREENSAVER_INTERVAL_SECONDS, seconds)
    }

    fun setScreensaverTransition(transition: String) = viewModelScope.launch(Dispatchers.IO) {
        settingsRepository.saveString(SettingsRepository.SCREENSAVER_TRANSITION, transition)
    }

    fun setScreensaverImageUris(uris: List<String>) = viewModelScope.launch(Dispatchers.IO) {
        settingsRepository.saveString(SettingsRepository.SCREENSAVER_IMAGE_URIS, gson.toJson(uris.distinct()))
    }

    suspend fun importScreensaverImages(uris: List<android.net.Uri>): List<String> =
        screensaverImageStore.importUris(uris)

    suspend fun deleteScreensaverImages(removed: List<String>) {
        screensaverImageStore.removeUris(removed)
    }

    fun setScreensaverShowUpcoming(enabled: Boolean) = viewModelScope.launch(Dispatchers.IO) {
        settingsRepository.saveBoolean(SettingsRepository.SCREENSAVER_SHOW_UPCOMING, enabled)
    }
    val hideSubChannels: StateFlow<Boolean> = settingsRepository.hideSubChannels.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        false
    )
    val hideLauncherAppLabels: StateFlow<Boolean> = settingsRepository.hideLauncherAppLabels.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        false
    )
    val hideAppsTab: StateFlow<Boolean> = settingsRepository.hideAppsTab.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        false
    )
    val launcherAppColumns: StateFlow<String> = settingsRepository.launcherAppColumns.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        "AUTO"
    )
    val uiSoundEffectsMode: StateFlow<com.beeregg2001.komorebi.common.UiSoundEffectMode> =
        settingsRepository.uiSoundEffectsMode.stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(5000),
            com.beeregg2001.komorebi.common.UiSoundEffectMode.OFF,
        )
    val focusScrollMode: StateFlow<com.beeregg2001.komorebi.data.FocusScrollMode> =
        settingsRepository.focusScrollMode.stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(5000),
            com.beeregg2001.komorebi.data.FocusScrollMode.SAFE_MARGIN,
        )
    val tabBoundaryHintSeenCount: StateFlow<Int> = settingsRepository.tabBoundaryHintSeenCount.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        0
    )

    fun updateUiSoundEffectsMode(mode: com.beeregg2001.komorebi.common.UiSoundEffectMode) {
        viewModelScope.launch {
            settingsRepository.saveString(
                SettingsRepository.UI_SOUND_EFFECTS_MODE,
                mode.name,
            )
        }
    }

    fun updateFocusScrollMode(mode: com.beeregg2001.komorebi.data.FocusScrollMode) {
        viewModelScope.launch {
            settingsRepository.saveString(
                SettingsRepository.FOCUS_SCROLL_MODE,
                mode.name,
            )
        }
    }

    fun recordTabBoundaryHintSeen(maxCount: Int = 5) {
        viewModelScope.launch {
            settingsRepository.incrementTabBoundaryHintSeenCount(maxCount)
        }
    }
    val lateNightWatchMode: StateFlow<String> = settingsRepository.lateNightWatchMode.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        "OFF"
    )
    val spoilerBlurEnabled: StateFlow<String> = settingsRepository.spoilerBlurEnabled.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        "OFF"
    )
    val jikkyoFestivalAlert: StateFlow<String> = settingsRepository.jikkyoFestivalAlert.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        "OFF"
    )
    val cmPanicZapEnabled: StateFlow<String> = settingsRepository.cmPanicZapEnabled.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        "OFF"
    )
    val randomGachaEnabled: StateFlow<String> = settingsRepository.randomGachaEnabled.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        "ON"
    )

    val geminiApiKey: StateFlow<String> = settingsRepository.geminiApiKey.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        ""
    )

    // ★ 追加: 番組表設定の StateFlow
    val epgColumnCount: StateFlow<String> = settingsRepository.epgColumnCount.stateIn(
        viewModelScope, SharingStarted.WhileSubscribed(5000), "7"
    )
    val epgFontSizeScale: StateFlow<String> = settingsRepository.epgFontSizeScale.stateIn(
        viewModelScope, SharingStarted.WhileSubscribed(5000), "1.0"
    )
    val epgVisibleHours: StateFlow<String> = settingsRepository.epgVisibleHours.stateIn(
        viewModelScope, SharingStarted.WhileSubscribed(5000), "6"
    )

    val smbServerList: StateFlow<List<SmbServer>> = settingsRepository.smbServerList
        .map { json ->
            try {
                val type = object : TypeToken<List<SmbServer>>() {}.type
                gson.fromJson<List<SmbServer>>(json, type) ?: emptyList()
            } catch (e: Exception) {
                emptyList()
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val postRecordingBatchList: StateFlow<List<PostRecordingBatch>> =
        settingsRepository.postRecordingBatchList
            .map { json ->
                try {
                    val type = object : TypeToken<List<PostRecordingBatch>>() {}.type
                    gson.fromJson<List<PostRecordingBatch>>(json, type) ?: emptyList()
                } catch (e: Exception) {
                    emptyList()
                }
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())


    init {
        viewModelScope.launch(Dispatchers.IO) {
            tifSupported.value = context.isTelevisionDevice() && runCatching { TifInput.isSupported(context) }.getOrDefault(false)
        }
        // ★ 修正: 初期化時の重い同期処理をバックグラウンドに回し、UI描画後に遅らせる
        viewModelScope.launch {
            delay(1500)
            forceSyncStreamQualities()
        }
    }

    private suspend fun forceSyncStreamQualities() {
        withContext(Dispatchers.IO) {
            try {
                val backend = settingsRepository.backendType.first()
                val preLive = settingsRepository.liveQuality.first()
                val preVideo = settingsRepository.videoQuality.first()

                if (backend == "EPGSTATION") {
                    _dynamicQualities.value = backend to playbackQualityCatalog.live(StreamSource.EPGSTATION, false)
                } else if (backend == "EDCB") {
                    val fetched = playbackQualityCatalog.refreshEdcb()
                    if (fetched.isNotEmpty()) {
                        _dynamicQualities.value = backend to fetched

                        val postLive = settingsRepository.liveQuality.first()
                        val postVideo = settingsRepository.videoQuality.first()

                        if (preLive == postLive && fetched.none { it.value == postLive }) {
                            settingsRepository.saveString(
                                SettingsRepository.LIVE_QUALITY,
                                fetched.first().value
                            )
                        }
                        if (preVideo == postVideo && fetched.none { it.value == postVideo }) {
                            settingsRepository.saveString(
                                SettingsRepository.VIDEO_QUALITY,
                                fetched.first().value
                            )
                        }
                    } else {
                        _dynamicQualities.value = null
                    }
                } else if (backend == "KONOMITV") {
                    settingsRepository.saveString(SettingsRepository.AVAILABLE_STREAM_QUALITIES, "")
                    val defQualities = StreamQuality.DEFAULT_QUALITIES

                    val postLive = settingsRepository.liveQuality.first()
                    val postVideo = settingsRepository.videoQuality.first()

                    if (preLive == postLive && defQualities.none { it.value == postLive }) {
                        settingsRepository.saveString(
                            SettingsRepository.LIVE_QUALITY,
                            defQualities.first().value
                        )
                    }
                    if (preVideo == postVideo && defQualities.none { it.value == postVideo }) {
                        settingsRepository.saveString(
                            SettingsRepository.VIDEO_QUALITY,
                            defQualities.first().value
                        )
                    }
                } else {
                    settingsRepository.saveString(SettingsRepository.AVAILABLE_STREAM_QUALITIES, "")
                }
            } catch (e: Exception) {
                Log.e("SettingsViewModel", "Failed to sync stream qualities to cache", e)
                _dynamicQualities.value = null
            }
        }
    }

    // ★ 追加: 番組表設定の更新メソッド
    fun updateEpgColumnCount(value: String) = viewModelScope.launch(Dispatchers.IO) {
        settingsRepository.saveString(SettingsRepository.EPG_COLUMN_COUNT, value)
    }

    fun updateEpgFontSizeScale(value: String) = viewModelScope.launch(Dispatchers.IO) {
        settingsRepository.saveString(SettingsRepository.EPG_FONT_SIZE_SCALE, value)
    }

    fun updateEpgVisibleHours(value: String) = viewModelScope.launch(Dispatchers.IO) {
        settingsRepository.saveString(SettingsRepository.EPG_VISIBLE_HOURS, value)
    }

    fun setCmSkipMode(mode: CmSkipMode) = viewModelScope.launch(Dispatchers.IO) {
        actions.setAutoCmSkip(mode.name)
    }

    fun updateVideoPlaybackSpeed(speed: Float) = viewModelScope.launch(Dispatchers.IO) {
        settingsRepository.saveString(SettingsRepository.VIDEO_PLAYBACK_SPEED, speed.toString())
    }

    fun updateSmbSubtitleEnabled(enabled: Boolean) = viewModelScope.launch(Dispatchers.IO) {
        actions.setSmbSubtitleEnabled(enabled)
    }

    fun updateSmbSubtitleStyle(styleKey: String) = viewModelScope.launch(Dispatchers.IO) {
        actions.setSmbSubtitleStyle(styleKey)
    }

    fun updateSmbSubtitleSize(sizeKey: String) = viewModelScope.launch(Dispatchers.IO) {
        actions.setSmbSubtitleSize(sizeKey)
    }

    fun updateSmbTitleMode(modeKey: String) = viewModelScope.launch(Dispatchers.IO) {
        actions.setSmbTitleMode(modeKey)
    }

    fun updateLiveQuality(value: String) = viewModelScope.launch(Dispatchers.IO) {
        settingsRepository.saveString(SettingsRepository.LIVE_QUALITY, value)
    }

    fun updateVideoQuality(value: String) = viewModelScope.launch(Dispatchers.IO) {
        settingsRepository.saveString(SettingsRepository.VIDEO_QUALITY, value)
    }

    fun updateLiveQualityCellular(value: String) = viewModelScope.launch(Dispatchers.IO) {
        settingsRepository.saveString(SettingsRepository.LIVE_QUALITY_CELLULAR, value)
    }

    fun updateVideoQualityCellular(value: String) = viewModelScope.launch(Dispatchers.IO) {
        settingsRepository.saveString(SettingsRepository.VIDEO_QUALITY_CELLULAR, value)
    }

    fun updateLiveSubtitleDefault(value: String) = viewModelScope.launch(Dispatchers.IO) {
        settingsRepository.saveString(SettingsRepository.LIVE_SUBTITLE_DEFAULT, value)
    }

    fun updateVideoSubtitleDefault(value: String) = viewModelScope.launch(Dispatchers.IO) {
        settingsRepository.saveString(SettingsRepository.VIDEO_SUBTITLE_DEFAULT, value)
    }

    fun updateCommentDefaultDisplay(value: String) = viewModelScope.launch(Dispatchers.IO) {
        settingsRepository.saveString(SettingsRepository.COMMENT_DEFAULT_DISPLAY, value)
    }

    fun updateCommentOpacity(value: Float) {
        viewModelScope.launch { actions.setCommentParameter(CommentParameter.OPACITY, value.toString()) }
    }

    private suspend fun connectionConfigurationChanged(
        before: com.beeregg2001.komorebi.data.ConnectionSettingsSnapshot,
        saved: com.beeregg2001.komorebi.data.ConnectionSettingsSnapshot,
    ) {
        val owner = settingsRepository.recordCacheOwner.first()
        val previousOwner = owner ?: before.recordCacheIdentity()
        val nextOwner = saved.recordCacheIdentity()
        if (nextOwner != null && previousOwner != null && previousOwner != nextOwner) {
            syncEngine.clearDatabase()
        }
        if (nextOwner != null) settingsRepository.setRecordCacheOwner(nextOwner)
        _dataRefreshRevision.value++
        viewModelScope.launch { forceSyncStreamQualities() }
    }

    internal suspend fun loadConnectionSettings(): com.beeregg2001.komorebi.data.ConnectionSettingsSnapshot =
        withContext(Dispatchers.IO) { settingsRepository.connectionSettings() }

    internal suspend fun saveConnectionSettings(
        snapshot: com.beeregg2001.komorebi.data.ConnectionSettingsSnapshot,
    ): com.beeregg2001.komorebi.data.ConnectionSettingsSnapshot = withContext(Dispatchers.IO) {
        connectionUpdateMutex.withLock {
            val before = settingsRepository.connectionSettings()
            val saved = settingsRepository.saveConnectionSettings(snapshot)
            connectionConfigurationChanged(before, saved)
            saved
        }
    }

    internal suspend fun saveHeaderProfiles(
        headerProfiles: ConnectionHeaderProfiles,
    ): ConnectionHeaderProfiles = withContext(Dispatchers.IO) {
        connectionUpdateMutex.withLock {
            val saved = settingsRepository.saveHeaderProfiles(headerProfiles)
            _dataRefreshRevision.value++
            saved
        }
    }

    private fun updateConnectionField(key: androidx.datastore.preferences.core.Preferences.Key<String>, value: String) =
        viewModelScope.launch(Dispatchers.IO) { connectionUpdateMutex.withLock {
            val before = settingsRepository.connectionSettings()
            if (settingsRepository.recordCacheOwner.first() == null) {
                settingsRepository.setRecordCacheOwner(before.recordCacheIdentity() ?: "unowned")
            }
            settingsRepository.saveString(key, value)
            connectionConfigurationChanged(before, settingsRepository.connectionSettings())
        } }

    fun updateBackendType(newType: String) = updateConnectionField(SettingsRepository.BACKEND_TYPE, newType)
    fun updateEpgStationIp(ip: String) = updateConnectionField(SettingsRepository.EPGSTATION_IP, ip)
    fun updateEpgStationPort(port: String) = updateConnectionField(SettingsRepository.EPGSTATION_PORT, port)
    fun updateEdcbIp(ip: String) = updateConnectionField(SettingsRepository.EDCB_IP, ip)
    fun updateEdcbPort(port: String) = updateConnectionField(SettingsRepository.EDCB_PORT, port)
    fun updateEdcbHttpPort(port: String) = updateConnectionField(SettingsRepository.EDCB_HTTP_PORT, port)
    fun updateMirakurunPort(port: String) = updateConnectionField(SettingsRepository.MIRAKURUN_PORT, port)
    fun updateMirakurunIp(ip: String) = updateConnectionField(SettingsRepository.MIRAKURUN_IP, ip)
    fun updateKonomiIp(ip: String) = updateConnectionField(SettingsRepository.KONOMI_IP, ip)
    fun updateKonomiPort(port: String) = updateConnectionField(SettingsRepository.KONOMI_PORT, port)

    fun updateEdcbRecordPlayMethod(method: String) = viewModelScope.launch(Dispatchers.IO) {
        settingsRepository.saveString(SettingsRepository.EDCB_RECORD_PLAY_METHOD, method)
        _dataRefreshRevision.value++
        forceSyncStreamQualities()
    }

    val jellyfinSettings: StateFlow<JellyfinSettingsSnapshot> =
        settingsRepository.jellyfinSettings.stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(5000),
            JellyfinSettingsSnapshot(),
        )

    suspend fun startJellyfinQuickConnect(
        rawUrl: String,
        access: ConnectionHeaderProfiles? = null,
    ): com.beeregg2001.komorebi.data.repository.jellyfin.JellyfinQuickConnect =
        jellyfinAuthService.startJellyfinQuickConnect(rawUrl, access)

    suspend fun pollJellyfinQuickConnect(
        session: com.beeregg2001.komorebi.data.repository.jellyfin.JellyfinQuickConnect,
    ): Boolean =
        jellyfinAuthService.pollJellyfinQuickConnect(session).also { saved ->
            if (saved) _dataRefreshRevision.value++
        }

    suspend fun connectJellyfin(
        serverUrl: String,
        username: String,
        password: String,
        apiToken: String = "",
    ): Result<JellyfinSettingsSnapshot> =
        jellyfinAuthService.connectJellyfin(serverUrl, username, password, apiToken)
            .onSuccess { _dataRefreshRevision.value++ }

    fun updateJellyfinUrl(rawUrl: String) = viewModelScope.launch(Dispatchers.IO) {
        val before = settingsRepository.jellyfinSettingsSnapshot()
        val after = settingsRepository.saveJellyfinUrl(rawUrl)
        if (before != after) {
            _dataRefreshRevision.value++
        }
    }

    fun disconnectJellyfin(keepUrl: Boolean = true) = viewModelScope.launch(Dispatchers.IO) {
        val remote = jellyfinHonoLink?.forget() == true
        settingsRepository.clearJellyfinCredentials(keepUrl = keepUrl && !remote)
        _dataRefreshRevision.value++
    }

    fun setJellyfinEnabled(enabled: Boolean) = viewModelScope.launch(Dispatchers.IO) {
        settingsRepository.setJellyfinEnabled(enabled)
        _dataRefreshRevision.value++
    }

    fun triggerFullSync() {
        _dataRefreshRevision.value++
        viewModelScope.launch { syncEngine.clearDatabase() }
    }

    fun clearChannelLogoCache() {
        viewModelScope.launch { cacheManager.clearChannelLogoCache() }
    }

    fun clearThumbnailCache() {
        viewModelScope.launch { cacheManager.clearThumbnailCache() }
    }

    fun clearEpgCache() {
        _dataRefreshRevision.value++
        viewModelScope.launch { cacheManager.clearEpgCache() }
    }

    fun clearAllCache() {
        _dataRefreshRevision.value++
        viewModelScope.launch {
            cacheManager.clearAll()
            syncEngine.clearDatabase()
        }
    }

    fun addPostRecordingBatch(name: String, path: String) {
        viewModelScope.launch(Dispatchers.IO) {
            val json = settingsRepository.postRecordingBatchList.first()
            val currentList = try {
                val type = object : TypeToken<List<PostRecordingBatch>>() {}.type
                gson.fromJson<List<PostRecordingBatch>>(json, type) ?: emptyList()
            } catch (e: Exception) {
                emptyList()
            }.toMutableList()

            currentList.add(PostRecordingBatch(name, path))
            settingsRepository.saveString(
                SettingsRepository.POST_RECORDING_BATCH_LIST,
                gson.toJson(currentList)
            )
        }
    }

    fun deletePostRecordingBatch(batch: PostRecordingBatch) {
        viewModelScope.launch(Dispatchers.IO) {
            val json = settingsRepository.postRecordingBatchList.first()
            val currentList = try {
                val type = object : TypeToken<List<PostRecordingBatch>>() {}.type
                gson.fromJson<List<PostRecordingBatch>>(json, type) ?: emptyList()
            } catch (e: Exception) {
                emptyList()
            }.toMutableList()

            currentList.remove(batch)
            settingsRepository.saveString(
                SettingsRepository.POST_RECORDING_BATCH_LIST,
                gson.toJson(currentList)
            )
        }
    }

    fun saveSmbServer(server: SmbServer, ownerElevated: Boolean = false) {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                settingsRepository.saveSmbServer(
                    server = server,
                    isOwnerOrElevated = if (ownerElevated) true else null,
                )
            }.onFailure { error ->
                Log.w("SettingsViewModel", "Failed to save SMB server", error)
            }
        }
    }

    suspend fun saveSmbServerResult(server: SmbServer, ownerElevated: Boolean = false): Result<Unit> =
        runCatching {
            settingsRepository.saveSmbServer(
                server = server,
                isOwnerOrElevated = if (ownerElevated) true else null,
            )
        }

    fun deleteSmbServer(serverId: String, ownerElevated: Boolean = false) {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                settingsRepository.deleteSmbServer(
                    serverId = serverId,
                    isOwnerOrElevated = if (ownerElevated) true else null,
                )
            }.onFailure { error ->
                Log.w("SettingsViewModel", "Failed to delete SMB server", error)
            }
        }
    }

    suspend fun deleteSmbServerResult(serverId: String, ownerElevated: Boolean = false): Result<Unit> =
        runCatching {
            settingsRepository.deleteSmbServer(
                serverId = serverId,
                isOwnerOrElevated = if (ownerElevated) true else null,
            )
        }

    fun updateAppTheme(themeName: String) {
        viewModelScope.launch(Dispatchers.IO) {
            actions.setAppTheme(themeName)
        }
    }

    fun updateDefaultRecordListView(viewType: String) {
        viewModelScope.launch(Dispatchers.IO) {
            actions.setDefaultRecordListView(viewType)
        }
    }

    suspend fun getStartupTabOnce(): String {
        return settingsRepository.getStartupTabOnce()
    }

    suspend fun loadStartupSettings(): StartupSettingsSnapshot = StartupSettingsSnapshot(
        startupTab = settingsRepository.getStartupTabOnce(),
        startupChannel = settingsRepository.startupChannel.first(),
        hideAppsTab = settingsRepository.hideAppsTab.first(),
        startupFocusTarget = settingsRepository.startupFocusTarget.first(),
    )

    fun updateStartupFocusTarget(value: String) = viewModelScope.launch(Dispatchers.IO) {
        settingsRepository.saveString(
            SettingsRepository.STARTUP_FOCUS_TARGET,
            StartupFocusTarget.fromPreference(value).name
        )
    }

    fun updateStartupChannel(value: String) = viewModelScope.launch(Dispatchers.IO) {
        settingsRepository.saveString(
            SettingsRepository.STARTUP_CHANNEL,
            value
        )
    }

    fun updatePlayerClockMode(value: String) = viewModelScope.launch(Dispatchers.IO) {
        settingsRepository.saveString(SettingsRepository.PLAYER_CLOCK_MODE, PlayerClockMode.fromPreference(value).name)
    }

    fun toggleShowLiveProgramTransitionTitle() = viewModelScope.launch(Dispatchers.IO) {
        settingsRepository.saveBoolean(
            SettingsRepository.SHOW_LIVE_PROGRAM_TRANSITION_TITLE,
            !settingsRepository.showLiveProgramTransitionTitle.first()
        )
    }

    fun updateTimeFormat(value: String) = viewModelScope.launch(Dispatchers.IO) {
        settingsRepository.saveString(
            SettingsRepository.TIME_FORMAT,
            value
        )
    }

    fun toggleHideSubChannels() {
        viewModelScope.launch(Dispatchers.IO) {
            settingsRepository.saveBoolean(
                SettingsRepository.HIDE_SUB_CHANNELS,
                !settingsRepository.hideSubChannels.first()
            )
            _dataRefreshRevision.value++
        }
    }

    fun toggleShowBangumiChineseInfo() {
        viewModelScope.launch(Dispatchers.IO) {
            settingsRepository.saveBoolean(
                SettingsRepository.SHOW_BANGUMI_CHINESE_INFO,
                !settingsRepository.showBangumiChineseInfo.first()
            )
        }
    }

    fun toggleTifIntegration() {
        viewModelScope.launch(Dispatchers.IO) {
            val currentBackend = settingsRepository.backendType.first()
            if (!TifIntegrationPolicy.canDisable(currentBackend)) return@launch
            settingsRepository.saveBoolean(
                SettingsRepository.TIF_INTEGRATION_ENABLED,
                !settingsRepository.tifIntegrationEnabled.first()
            )
            _dataRefreshRevision.value++
        }
    }

    fun toggleTifHideEmptyInputs() {
        viewModelScope.launch(Dispatchers.IO) {
            settingsRepository.saveBoolean(
                SettingsRepository.TIF_HIDE_EMPTY_INPUTS,
                !settingsRepository.tifHideEmptyInputs.first()
            )
        }
    }

    fun updateTifNoSignalStyle(value: String) = viewModelScope.launch(Dispatchers.IO) {
        settingsRepository.saveString(
            SettingsRepository.TIF_NO_SIGNAL_STYLE,
            TifNoSignalStyle.fromPreference(value).name
        )
    }

    fun updateTifNoSignalAccentColor(value: String) = viewModelScope.launch(Dispatchers.IO) {
        settingsRepository.saveString(
            SettingsRepository.TIF_NO_SIGNAL_ACCENT_COLOR,
            com.beeregg2001.komorebi.data.TifNoSignalAccentColor.fromPreference(value).name
        )
    }

    fun toggleDeepTvFeature(feature: DeepTvFeature) = viewModelScope.launch(Dispatchers.IO) {
        settingsRepository.toggleDeepTvFeature(feature)
    }

    fun setBackgroundPlaybackMode(mode: com.beeregg2001.komorebi.data.BackgroundPlaybackMode) =
        viewModelScope.launch(Dispatchers.IO) {
            settingsRepository.setBackgroundPlaybackMode(mode)
        }

    fun toggleHideAppsTab() {
        viewModelScope.launch(Dispatchers.IO) {
            settingsRepository.saveBoolean(
                SettingsRepository.HIDE_APPS_TAB,
                !settingsRepository.hideAppsTab.first()
            )
        }
    }

    fun updateLauncherAppColumns(value: String) = viewModelScope.launch(Dispatchers.IO) {
        settingsRepository.saveString(SettingsRepository.LAUNCHER_APP_COLUMNS, value)
    }

    internal val setupWebServerController = SetupWebServerController(
        context = context,
        settingsRepository = settingsRepository,
        jellyfinAuthService = jellyfinAuthService,
        screensaverImageStore = screensaverImageStore,
        coroutineScope = viewModelScope,
        connectionUpdateMutex = connectionUpdateMutex,
        onDataChanged = { _dataRefreshRevision.value++ },
        onConnectionConfigurationChanged = ::connectionConfigurationChanged,
        currentHonomiUserName = { honomiSession.value?.userName },
        createHonomiPairing = ::createHonomiPairing,
        pollHonomiPairing = { pairing, isActive ->
            honomiAuthRepository.get().pollPairing(pairing, isActive)
        },
        onHonomiPaired = profileSessionCoordinator::launchWatchHistorySync,
        onHonomiLogout = ::logoutHonomi,
        profileRepository = profileRepository,
        profileSessionCoordinator = profileSessionCoordinator,
    )

    val localIpAddress: StateFlow<String> = setupWebServerController.localIpAddress
    val connectionSetupState: StateFlow<ConnectionSetupUiState> =
        setupWebServerController.connectionSetupState

    fun startConnectionSetup(source: String? = null) =
        setupWebServerController.startConnectionSetup(source)

    fun startScreensaverSetup() =
        setupWebServerController.startScreensaverSetup()

    fun startGeminiLocalServer(
        errorMessage: String = androidx.core.content.ContextCompat.getContextForLanguage(context)
            .getString(R.string.settings_setup_page_open_error),
    ) = setupWebServerController.startGeminiLocalServer(errorMessage)

    fun stopGeminiLocalServer() =
        setupWebServerController.stopGeminiLocalServer()

    override fun onCleared() {
        setupWebServerController.shutdown()
        super.onCleared()
    }

}
