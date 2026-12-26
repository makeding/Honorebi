package com.beeregg2001.komorebi.viewmodel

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
import com.beeregg2001.komorebi.data.JellyfinSettingsSnapshot
import com.beeregg2001.komorebi.data.SettingsRepository
import com.beeregg2001.komorebi.data.api.interceptor.CloudflareAccessConfiguration
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import javax.inject.Named
import com.beeregg2001.komorebi.data.local.AppDatabase
import com.beeregg2001.komorebi.data.sync.RecordSyncEngine
import com.beeregg2001.komorebi.data.model.StreamQuality
import com.beeregg2001.komorebi.data.model.CmSkipMode
import com.beeregg2001.komorebi.data.repository.CacheManager
import com.beeregg2001.komorebi.data.repository.WatchHistoryRepository
import com.beeregg2001.komorebi.ui.player.PlaybackQualityCatalog
import com.beeregg2001.komorebi.util.AppUpdater
import com.beeregg2001.komorebi.util.UpdateState
import com.beeregg2001.komorebi.data.auth.HonomiAuthRepository
import com.beeregg2001.komorebi.data.auth.HonomiSession
import com.beeregg2001.komorebi.data.model.DeviceAuthRequest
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
import io.ktor.server.engine.embeddedServer
import io.ktor.server.engine.EmbeddedServer
import io.ktor.server.cio.CIO
import io.ktor.server.cio.CIOApplicationEngine
import io.ktor.server.routing.routing
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.response.respondText
import io.ktor.server.request.receiveParameters
import io.ktor.http.ContentType
import io.ktor.server.application.call
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import com.beeregg2001.komorebi.setup.*
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

@Keep
data class PostRecordingBatch(
    val name: String,
    val path: String
)

@Keep
data class SmbServer(
    val id: String = java.util.UUID.randomUUID().toString(),
    val name: String,
    val ip: String,
    val port: String,
    val user: String,
    val password: String,
    val isShared: Boolean? = null,
    val ownerProfileId: String? = null,
) {
    val effectiveShared: Boolean
        get() = isShared != false

    fun isVisibleTo(profileId: String): Boolean =
        effectiveShared || ownerProfileId == profileId
}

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
    private val watchHistoryRepository: WatchHistoryRepository,
    private val playbackQualityCatalog: PlaybackQualityCatalog,
    private val cacheManager: CacheManager,
    private val appUpdater: AppUpdater,
    val nhkExclusionRepository: com.beeregg2001.komorebi.data.repository.NHKExclusionRepository,
    private val smbWatchHistoryStore: com.beeregg2001.komorebi.data.repository.SmbWatchHistoryStore,
    @Named("access") private val accessOkHttpClient: OkHttpClient,
) : ViewModel() {

    val nhkExclusionState = nhkExclusionRepository.state
    val smbWatchHistory = smbWatchHistoryStore.historyFlow
    val updateState: StateFlow<UpdateState> = appUpdater.updateState

    fun saveSmbWatchProgress(
        item: com.beeregg2001.komorebi.ui.video.smb.SmbItem,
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

    fun setNHKExclusionMode(mode: com.beeregg2001.komorebi.data.model.NHKExclusionMode) {
        viewModelScope.launch { nhkExclusionRepository.setMode(mode) }
    }

    private val gson get() = SharedGson.instance
    private val connectionUpdateMutex = Mutex()
    internal val screensaverImageStore = ScreensaverImageStore(context, settingsRepository)

    private val _dynamicQualities = MutableStateFlow<List<StreamQuality>?>(null)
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
            dynamicQualities = dynamicList,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), StreamQuality.DEFAULT_QUALITIES)

    val totalRecordCount: StateFlow<Int> = db.recordedProgramDao().getTotalCountFlow()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)

    val lastSyncedAt: StateFlow<Long> = db.syncMetaDao().getSyncMetaFlow()
        .map { it?.lastSyncedAt ?: 0L }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0L)

    suspend fun createHonomiPairing(): Result<DeviceAuthRequest> {
        _honomiLoginInProgress.value = true
        return honomiAuthRepository.get().createPairing().also { _honomiLoginInProgress.value = false }
    }

    suspend fun pollHonomiPairing(pairing: DeviceAuthRequest): Result<HonomiSession?> {
        return honomiAuthRepository.get().pollPairing(pairing).onSuccess { session ->
            if (session != null) watchHistoryRepository.syncWithServer()
        }
    }

    fun logoutHonomi() {
        viewModelScope.launch { honomiAuthRepository.get().logout() }
    }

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
        true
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
        viewModelScope, SharingStarted.Eagerly, false
    )
    val screensaverTimeoutMinutes: StateFlow<Int> = settingsRepository.screensaverTimeoutMinutes.stateIn(
        viewModelScope, SharingStarted.Eagerly, 5
    )
    val screensaverPlayerTimeoutMinutes: StateFlow<Int> = settingsRepository.screensaverPlayerTimeoutMinutes.stateIn(
        viewModelScope, SharingStarted.Eagerly, 10
    )
    val screensaverPlayerStyle: StateFlow<String> = settingsRepository.screensaverPlayerStyle.stateIn(
        viewModelScope, SharingStarted.Eagerly, "SLIDESHOW"
    )
    val playerEndSleepMinutes: StateFlow<Int> = settingsRepository.playerEndSleepMinutes.stateIn(
        viewModelScope, SharingStarted.Eagerly, 60
    )
    val screensaverSleepMinutes: StateFlow<Int> = settingsRepository.screensaverSleepMinutes.stateIn(
        viewModelScope, SharingStarted.Eagerly, 0
    )
    val noSignalAllowSleep: StateFlow<Boolean> = settingsRepository.noSignalAllowSleep.stateIn(
        viewModelScope, SharingStarted.Eagerly, false
    )
    val screensaverIntervalSeconds: StateFlow<Int> = settingsRepository.screensaverIntervalSeconds.stateIn(
        viewModelScope, SharingStarted.Eagerly, 30
    )
    val screensaverTransition: StateFlow<String> = settingsRepository.screensaverTransition.stateIn(
        viewModelScope, SharingStarted.Eagerly, "FADE"
    )
    val screensaverImageUris: StateFlow<List<String>> = settingsRepository.screensaverImageUris
        .map { json -> runCatching { gson.fromJson(json, Array<String>::class.java)?.toList().orEmpty() }.getOrDefault(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val screensaverShowUpcoming: StateFlow<Boolean> = settingsRepository.screensaverShowUpcoming.stateIn(
        viewModelScope, SharingStarted.Eagerly, false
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
            tifSupported.value = runCatching { TifInput.isSupported(context) }.getOrDefault(false)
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

                if (backend == "EDCB") {
                    val fetched = playbackQualityCatalog.refreshEdcb()
                    if (fetched.isNotEmpty()) {
                        _dynamicQualities.value = fetched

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
                        _dynamicQualities.value = emptyList()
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
                _dynamicQualities.value = emptyList()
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
        settingsRepository.saveString(SettingsRepository.AUTO_CM_SKIP, mode.name)
    }

    fun updateVideoPlaybackSpeed(speed: Float) = viewModelScope.launch(Dispatchers.IO) {
        settingsRepository.saveString(SettingsRepository.VIDEO_PLAYBACK_SPEED, speed.toString())
    }

    fun updateSmbSubtitleEnabled(enabled: Boolean) = viewModelScope.launch(Dispatchers.IO) {
        settingsRepository.saveString(
            SettingsRepository.SMB_SUBTITLE_ENABLED,
            if (enabled) "ON" else "OFF"
        )
    }

    fun updateSmbSubtitleStyle(styleKey: String) = viewModelScope.launch(Dispatchers.IO) {
        settingsRepository.saveString(SettingsRepository.SMB_SUBTITLE_STYLE, styleKey)
    }

    fun updateSmbSubtitleSize(sizeKey: String) = viewModelScope.launch(Dispatchers.IO) {
        settingsRepository.saveString(SettingsRepository.SMB_SUBTITLE_SIZE, sizeKey)
    }

    fun updateSmbTitleMode(modeKey: String) = viewModelScope.launch(Dispatchers.IO) {
        settingsRepository.saveString(SettingsRepository.SMB_TITLE_MODE, modeKey)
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

    fun updateConnectionField(key: androidx.datastore.preferences.core.Preferences.Key<String>, value: String) =
        viewModelScope.launch(Dispatchers.IO) { connectionUpdateMutex.withLock {
            val before = settingsRepository.connectionSettings()
            if (settingsRepository.recordCacheOwner.first() == null) {
                settingsRepository.setRecordCacheOwner(before.recordCacheIdentity() ?: "unowned")
            }
            settingsRepository.saveString(key, value)
            connectionConfigurationChanged(before, settingsRepository.connectionSettings())
        } }

    fun updateBackendType(newType: String) = updateConnectionField(SettingsRepository.BACKEND_TYPE, newType)
    fun updateEdcbIp(ip: String) = updateConnectionField(SettingsRepository.EDCB_IP, ip)
    fun updateEdcbPort(port: String) = updateConnectionField(SettingsRepository.EDCB_PORT, port)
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

    private fun buildJellyfinAuthHeader(deviceId: String, token: String? = null): String {
        val device = (android.os.Build.MODEL ?: "Android TV")
            .replace("\"", "'")
            .filter { !it.isISOControl() }
            .ifBlank { "Android TV" }
        val version = BuildConfig.VERSION_NAME.replace("\"", "'").ifBlank { "1.0.0" }
        val base = """MediaBrowser Client="Honorebi", Device="$device", DeviceId="$deviceId", Version="$version""""
        return if (token.isNullOrBlank()) base else """$base, Token="$token""""
    }

    private data class JellyfinAuthOutcome(
        val url: String,
        val username: String,
        val userId: String,
        val accessToken: String,
        val deviceId: String,
    )

    data class JellyfinQuickConnect(
        val code: String,
        val secret: String,
        val url: String,
        val deviceId: String,
        val access: ConnectionHeaderProfiles?,
    )

    private suspend fun jellyfinQuickRequest(
        url: String, deviceId: String, access: ConnectionHeaderProfiles?, path: String, body: String? = null,
    ): com.google.gson.JsonObject = withContext(Dispatchers.IO) {
        val builder = Request.Builder().url(url + path)
            .tag(HeaderProfileBackend::class.java, HeaderProfileBackend(HeaderProfileBackends.JELLYFIN))
            .tag(CloudflareAccessConfiguration::class.java, effectiveJellyfinAccessConfig(url, access))
            .header("Authorization", buildJellyfinAuthHeader(deviceId))
            .header("Accept", "application/json")
        if (body != null) builder.post(body.toRequestBody("application/json; charset=utf-8".toMediaType()))
        accessOkHttpClient.newCall(builder.build()).execute().use { response ->
            val responseBody = response.body.string()
            if (!response.isSuccessful) throw IllegalStateException(androidx.core.content.ContextCompat.getContextForLanguage(context).getString(R.string.settings_quick_connect_http_error , response.code))
            ensureNotHtmlResponse(response.header("Content-Type").orEmpty(), responseBody, url)
            gson.fromJson(responseBody, com.google.gson.JsonObject::class.java)
        }
    }

    suspend fun startJellyfinQuickConnect(rawUrl: String, access: ConnectionHeaderProfiles? = null): JellyfinQuickConnect {
        val url = ConnectionSourcePolicy.normalizeJellyfinUrl(rawUrl)
        require(url.isNotBlank()) { androidx.core.content.ContextCompat.getContextForLanguage(context).getString(R.string.settings_jellyfin_url_missing) }
        val deviceId = settingsRepository.getOrCreateJellyfinDeviceId()
        val result = jellyfinQuickRequest(url, deviceId, access, "/QuickConnect/Initiate", "{}")
        return JellyfinQuickConnect(result.get("Code").asString, result.get("Secret").asString, url, deviceId, access)
    }

    suspend fun pollJellyfinQuickConnect(session: JellyfinQuickConnect): Boolean {
        val encodedSecret = java.net.URLEncoder.encode(session.secret, "UTF-8")
        val state = jellyfinQuickRequest(session.url, session.deviceId, session.access, "/QuickConnect/Connect?secret=$encodedSecret")
        if (!state.get("Authenticated").asBoolean) return false
        val result = jellyfinQuickRequest(session.url, session.deviceId, session.access,
            "/Users/AuthenticateWithQuickConnect", gson.toJson(mapOf("Secret" to session.secret)))
        val user = result.getAsJsonObject("User")
        settingsRepository.saveJellyfinCredentials(
            url = session.url,
            username = user.get("Name").asString,
            userId = user.get("Id").asString,
            accessToken = result.get("AccessToken").asString,
            deviceId = session.deviceId,
            enabled = true,
        )
        _dataRefreshRevision.value++
        return true
    }

    private fun effectiveJellyfinAccessConfig(
        normalizedUrl: String,
        submittedAccess: ConnectionHeaderProfiles? = null,
    ): CloudflareAccessConfiguration {
        val base = settingsRepository.cloudflareAccessConfiguration.value
        val config = base.headerProfiles
        val profiles = submittedAccess?.resolve(config?.settings ?: HeaderProfileSettings(), context)
            ?: config?.settings ?: HeaderProfileSettings()
        return base.copy(
            headerProfiles = HeaderProfileConfiguration(profiles,
                config?.targets.orEmpty().filterNot { it.backend == HeaderProfileBackends.JELLYFIN } +
                    HeaderProfileTarget(HeaderProfileBackends.JELLYFIN, normalizedUrl)),
        )
    }

    private fun ensureNotHtmlResponse(contentType: String, body: String, normalizedUrl: String) {
        if (contentType.contains("text/html", ignoreCase = true) || body.trimStart().startsWith("<")) {
            Log.w("SettingsViewModel", "Jellyfin returned HTML instead of JSON for $normalizedUrl (possible Cloudflare Access redirect)")
            throw IllegalStateException(androidx.core.content.ContextCompat.getContextForLanguage(context).getString(R.string.settings_jellyfin_html_response))
        }
    }

    private suspend fun authenticateJellyfinCredentials(
        serverUrl: String,
        username: String,
        password: String,
        apiToken: String,
        submittedAccess: ConnectionHeaderProfiles? = null,
    ): JellyfinAuthOutcome = withContext(Dispatchers.IO) {
        val normalizedUrl = ConnectionSourcePolicy.normalizeJellyfinUrl(serverUrl)
        require(normalizedUrl.isNotBlank()) {
            androidx.core.content.ContextCompat.getContextForLanguage(context).getString(R.string.settings_jellyfin_invalid_url_example)
        }
        val cleanToken = apiToken.trim()
        val cleanUser = username.trim()
        require(cleanToken.isNotBlank() || cleanUser.isNotBlank()) {
            androidx.core.content.ContextCompat.getContextForLanguage(context).getString(R.string.settings_jellyfin_missing_credentials)
        }
        val deviceId = settingsRepository.getOrCreateJellyfinDeviceId()
        val accessConfig = effectiveJellyfinAccessConfig(normalizedUrl, submittedAccess)
        try {
            if (cleanToken.isNotBlank()) {
                val (resolvedUser, resolvedUserId) = verifyJellyfinApiToken(
                    normalizedUrl = normalizedUrl,
                    deviceId = deviceId,
                    token = cleanToken,
                    fallbackUsername = cleanUser,
                    accessConfig = accessConfig,
                )
                JellyfinAuthOutcome(
                    url = normalizedUrl,
                    username = resolvedUser,
                    userId = resolvedUserId,
                    accessToken = cleanToken,
                    deviceId = deviceId,
                )
            } else {
                val payload = gson.toJson(mapOf("Username" to cleanUser, "Pw" to password))
                val request = Request.Builder()
                    .url("$normalizedUrl/Users/AuthenticateByName")
                    .tag(HeaderProfileBackend::class.java, HeaderProfileBackend(HeaderProfileBackends.JELLYFIN))
                    .tag(CloudflareAccessConfiguration::class.java, accessConfig)
                    .header("Authorization", buildJellyfinAuthHeader(deviceId))
                    .header("Accept", "application/json")
                    .post(payload.toRequestBody("application/json; charset=utf-8".toMediaType()))
                    .build()
                accessOkHttpClient.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) {
                        Log.w("SettingsViewModel", "Jellyfin AuthenticateByName failed: HTTP ${response.code} for $normalizedUrl")
                        throw IllegalStateException(
                            when (response.code) {
                                400, 401, 403 -> androidx.core.content.ContextCompat.getContextForLanguage(context).getString(R.string.settings_jellyfin_invalid_credentials)
                                404 -> androidx.core.content.ContextCompat.getContextForLanguage(context).getString(R.string.settings_jellyfin_server_not_found)
                                else -> androidx.core.content.ContextCompat.getContextForLanguage(context).getString(R.string.settings_jellyfin_http_error , response.code)
                            }
                        )
                    }
                    val contentType = response.header("Content-Type").orEmpty()
                    val body = response.body.string()
                    ensureNotHtmlResponse(contentType, body, normalizedUrl)
                    val mapType = object : TypeToken<Map<String, Any?>>() {}.type
                    val parsed = gson.fromJson<Map<String, Any?>>(body, mapType)
                        ?: throw IllegalStateException(androidx.core.content.ContextCompat.getContextForLanguage(context).getString(R.string.settings_jellyfin_invalid_response))
                    val accessToken = (parsed["AccessToken"] as? String)?.trim().orEmpty()
                    if (accessToken.isBlank()) {
                        throw IllegalStateException(androidx.core.content.ContextCompat.getContextForLanguage(context).getString(R.string.settings_jellyfin_missing_access_token))
                    }
                    @Suppress("UNCHECKED_CAST")
                    val userMap = parsed["User"] as? Map<String, Any?>
                    val resolvedUserId = (userMap?.get("Id") as? String).orEmpty()
                    val resolvedUsername = (userMap?.get("Name") as? String)?.ifBlank { cleanUser } ?: cleanUser
                    JellyfinAuthOutcome(
                        url = normalizedUrl,
                        username = resolvedUsername,
                        userId = resolvedUserId,
                        accessToken = accessToken,
                        deviceId = deviceId,
                    )
                }
            }
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (e: IllegalArgumentException) {
            throw e
        } catch (e: IllegalStateException) {
            throw e
        } catch (e: com.google.gson.JsonSyntaxException) {
            Log.w("SettingsViewModel", "Jellyfin response JSON parse failed for $normalizedUrl", e)
            throw IllegalStateException(androidx.core.content.ContextCompat.getContextForLanguage(context).getString(R.string.settings_jellyfin_invalid_response))
        } catch (e: java.io.IOException) {
            Log.w("SettingsViewModel", "Jellyfin I/O error for $normalizedUrl", e)
            throw IllegalStateException(androidx.core.content.ContextCompat.getContextForLanguage(context).getString(R.string.settings_jellyfin_network_error))
        } catch (e: Exception) {
            Log.w("SettingsViewModel", "Jellyfin unexpected auth error for $normalizedUrl", e)
            throw IllegalStateException(androidx.core.content.ContextCompat.getContextForLanguage(context).getString(R.string.settings_jellyfin_connect_error))
        }
    }

    suspend fun connectJellyfin(
        serverUrl: String,
        username: String,
        password: String,
        apiToken: String = "",
    ): Result<JellyfinSettingsSnapshot> = withContext(Dispatchers.IO) {
        runCatching {
            val outcome = authenticateJellyfinCredentials(serverUrl, username, password, apiToken)
            settingsRepository.saveJellyfinCredentials(
                url = outcome.url,
                username = outcome.username,
                userId = outcome.userId,
                accessToken = outcome.accessToken,
                deviceId = outcome.deviceId,
                enabled = true,
            ).also { _dataRefreshRevision.value++ }
        }
    }

    private fun verifyJellyfinApiToken(
        normalizedUrl: String,
        deviceId: String,
        token: String,
        fallbackUsername: String,
        accessConfig: CloudflareAccessConfiguration = effectiveJellyfinAccessConfig(normalizedUrl),
    ): Pair<String, String> {
        val meRequest = Request.Builder()
            .url("$normalizedUrl/Users/Me")
            .tag(HeaderProfileBackend::class.java, HeaderProfileBackend(HeaderProfileBackends.JELLYFIN))
            .tag(CloudflareAccessConfiguration::class.java, accessConfig)
            .header("Authorization", buildJellyfinAuthHeader(deviceId, token))
            .header("Accept", "application/json")
            .get()
            .build()
        accessOkHttpClient.newCall(meRequest).execute().use { response ->
            if (response.isSuccessful) {
                val contentType = response.header("Content-Type").orEmpty()
                val body = response.body.string()
                ensureNotHtmlResponse(contentType, body, normalizedUrl)
                val mapType = object : TypeToken<Map<String, Any?>>() {}.type
                val parsed = runCatching { gson.fromJson<Map<String, Any?>>(body, mapType) }.getOrNull()
                val name = (parsed?.get("Name") as? String)?.takeIf { it.isNotBlank() }
                    ?: fallbackUsername.ifBlank { "API Key" }
                val id = (parsed?.get("Id") as? String).orEmpty()
                return name to id
            }
            if (response.code == 401 || response.code == 403) {
                Log.w("SettingsViewModel", "Jellyfin /Users/Me rejected token: HTTP ${response.code} for $normalizedUrl")
                throw IllegalStateException(androidx.core.content.ContextCompat.getContextForLanguage(context).getString(R.string.settings_jellyfin_invalid_api_token))
            }
        }
        val infoRequest = Request.Builder()
            .url("$normalizedUrl/System/Info")
            .tag(HeaderProfileBackend::class.java, HeaderProfileBackend(HeaderProfileBackends.JELLYFIN))
            .tag(CloudflareAccessConfiguration::class.java, accessConfig)
            .header("Authorization", buildJellyfinAuthHeader(deviceId, token))
            .header("Accept", "application/json")
            .get()
            .build()
        accessOkHttpClient.newCall(infoRequest).execute().use { response ->
            if (!response.isSuccessful) {
                Log.w("SettingsViewModel", "Jellyfin /System/Info failed: HTTP ${response.code} for $normalizedUrl")
                throw IllegalStateException(
                    when (response.code) {
                        401, 403 -> androidx.core.content.ContextCompat.getContextForLanguage(context).getString(R.string.settings_jellyfin_invalid_api_token)
                        404 -> androidx.core.content.ContextCompat.getContextForLanguage(context).getString(R.string.settings_jellyfin_server_not_found)
                        else -> androidx.core.content.ContextCompat.getContextForLanguage(context).getString(R.string.settings_jellyfin_http_error , response.code)
                    }
                )
            }
            val contentType = response.header("Content-Type").orEmpty()
            val body = response.body.string()
            ensureNotHtmlResponse(contentType, body, normalizedUrl)
            return fallbackUsername.ifBlank { "API Key" } to ""
        }
    }

    fun updateJellyfinUrl(rawUrl: String) = viewModelScope.launch(Dispatchers.IO) {
        val before = settingsRepository.jellyfinSettingsSnapshot()
        val after = settingsRepository.saveJellyfinUrl(rawUrl)
        if (before != after) {
            _dataRefreshRevision.value++
        }
    }

    fun disconnectJellyfin(keepUrl: Boolean = true) = viewModelScope.launch(Dispatchers.IO) {
        settingsRepository.clearJellyfinCredentials(keepUrl = keepUrl)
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
            settingsRepository.saveString(
                SettingsRepository.APP_THEME,
                themeName
            )
        }
    }

    fun updateDefaultRecordListView(viewType: String) {
        viewModelScope.launch(Dispatchers.IO) {
            settingsRepository.saveString(
                SettingsRepository.DEFAULT_RECORD_LIST_VIEW,
                viewType
            )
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

    private var ktorServer: EmbeddedServer<CIOApplicationEngine, CIOApplicationEngine.Configuration>? = null
    private val ktorServerMutex = kotlinx.coroutines.sync.Mutex()
    private val _localIpAddress = MutableStateFlow(getLocalIpAddress())
    val localIpAddress: StateFlow<String> = _localIpAddress

    private val _connectionSetupState = MutableStateFlow(com.beeregg2001.komorebi.setup.ConnectionSetupUiState())
    val connectionSetupState = _connectionSetupState.asStateFlow()

    fun startConnectionSetup(source: String? = null) {
        _connectionSetupState.value.session?.revoke()
        _connectionSetupState.value = ConnectionSetupUiState(ConnectionSetupSession(source = source))
        startGeminiLocalServer(
            errorMessage = androidx.core.content.ContextCompat.getContextForLanguage(context).getString(R.string.settings_setup_page_open_error)
        )
    }

    fun startScreensaverSetup() {
        _connectionSetupState.value.session?.revoke()
        _connectionSetupState.value = ConnectionSetupUiState(ConnectionSetupSession(source = "SCREENSAVER"))
        startGeminiLocalServer(
            errorMessage = androidx.core.content.ContextCompat.getContextForLanguage(context).getString(R.string.settings_screensaver_page_open_error)
        )
    }

    private suspend fun testJellyfinConnection(
        req: com.beeregg2001.komorebi.setup.JellyfinConnectionTestRequest,
    ): com.beeregg2001.komorebi.setup.JellyfinConnectionTestResult = withContext(Dispatchers.IO) {
        val normalizedUrl = ConnectionSourcePolicy.normalizeJellyfinUrl(req.url)
        if (normalizedUrl.isBlank()) {
            return@withContext com.beeregg2001.komorebi.setup.JellyfinConnectionTestResult(
                ok = false,
                code = "INVALID_URL",
                message = androidx.core.content.ContextCompat.getContextForLanguage(context).getString(R.string.settings_jellyfin_invalid_url_example),
            )
        }
        val hasNewSecret = !req.apiToken.isNullOrBlank() || req.password != null
        val stored = settingsRepository.jellyfinSettingsSnapshot()
        val existingMatches = stored.url == normalizedUrl && stored.accessToken.isNotBlank() &&
            (req.username.isBlank() || stored.username == req.username.trim())
        return@withContext try {
            if (hasNewSecret || (!existingMatches && req.username.isNotBlank())) {
                val outcome = authenticateJellyfinCredentials(
                    serverUrl = normalizedUrl,
                    username = req.username,
                    password = req.password.orEmpty(),
                    apiToken = req.apiToken.orEmpty(),
                )
                com.beeregg2001.komorebi.setup.JellyfinConnectionTestResult(
                    ok = true,
                    username = outcome.username,
                    message = androidx.core.content.ContextCompat.getContextForLanguage(context).getString(R.string.settings_jellyfin_connection_success , outcome.username),
                )
            } else if (existingMatches) {
                val deviceId = settingsRepository.getOrCreateJellyfinDeviceId()
                val (resolvedUser, _) = verifyJellyfinApiToken(
                    normalizedUrl = normalizedUrl,
                    deviceId = deviceId,
                    token = stored.accessToken,
                    fallbackUsername = stored.username,
                    accessConfig = effectiveJellyfinAccessConfig(normalizedUrl),
                )
                com.beeregg2001.komorebi.setup.JellyfinConnectionTestResult(
                    ok = true,
                    username = resolvedUser,
                    message = androidx.core.content.ContextCompat.getContextForLanguage(context).getString(R.string.settings_jellyfin_connection_success_resolved , resolvedUser),
                )
            } else {
                com.beeregg2001.komorebi.setup.JellyfinConnectionTestResult(
                    ok = false,
                    code = "CREDENTIALS_REQUIRED",
                    message = androidx.core.content.ContextCompat.getContextForLanguage(context).getString(R.string.settings_jellyfin_missing_credentials),
                )
            }
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (e: Exception) {
            com.beeregg2001.komorebi.setup.JellyfinConnectionTestResult(
                ok = false,
                code = "JELLYFIN_AUTH_FAILED",
                message = e.message ?: androidx.core.content.ContextCompat.getContextForLanguage(context).getString(R.string.settings_jellyfin_connection_failed),
            )
        }
    }

    private suspend fun loginJellyfinFromSetup(
        req: com.beeregg2001.komorebi.setup.JellyfinLoginRequest,
    ): com.beeregg2001.komorebi.data.ConnectionJellyfinSettings = connectionUpdateMutex.withLock {
        val outcome = try {
            authenticateJellyfinCredentials(
                serverUrl = req.url,
                username = req.username,
                password = req.password.orEmpty(),
                apiToken = "",
                submittedAccess = req.headerProfiles,
            )
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (e: Exception) {
            throw IllegalArgumentException(e.message ?: androidx.core.content.ContextCompat.getContextForLanguage(context).getString(R.string.settings_jellyfin_connection_failed))
        }
        val active = _connectionSetupState.value.session ?: throw SetupExpiredException()
        if (!active.accepts(active.token) || _connectionSetupState.value.session !== active) {
            throw SetupExpiredException()
        }
        settingsRepository.saveJellyfinCredentials(
            url = outcome.url,
            username = outcome.username,
            userId = outcome.userId,
            accessToken = outcome.accessToken,
            enabled = true,
        )
        _dataRefreshRevision.value++
        com.beeregg2001.komorebi.data.ConnectionJellyfinSettings(
            enabled = true,
            url = outcome.url,
            username = outcome.username,
            tokenConfigured = true,
        )
    }

    private suspend fun logoutJellyfinFromSetup(): com.beeregg2001.komorebi.data.ConnectionJellyfinSettings = connectionUpdateMutex.withLock {
        val active = _connectionSetupState.value.session ?: throw SetupExpiredException()
        if (!active.accepts(active.token) || _connectionSetupState.value.session !== active) {
            throw SetupExpiredException()
        }
        settingsRepository.clearJellyfinCredentials(keepUrl = true)
        _dataRefreshRevision.value++
        settingsRepository.connectionSettings().jellyfin
    }

    private suspend fun saveWebConnectionSettings(snapshot: com.beeregg2001.komorebi.data.ConnectionSettingsSnapshot): com.beeregg2001.komorebi.data.ConnectionSettingsSnapshot = connectionUpdateMutex.withLock {
        val before = settingsRepository.connectionSettings()
        val beforeJellyfin = settingsRepository.jellyfinSettingsSnapshot()
        if (settingsRepository.recordCacheOwner.first() == null) {
            settingsRepository.setRecordCacheOwner(before.recordCacheIdentity() ?: "unowned")
        }
        var preparedSnapshot = snapshot
        var resolvedJellyfinUserId: String? = null
        val submittedJellyfin = snapshot.jellyfin
        val jellyfinRawUrl = submittedJellyfin.url.trim()
        if (jellyfinRawUrl.isEmpty()) {
            preparedSnapshot = snapshot.copy(
                jellyfin = com.beeregg2001.komorebi.data.ConnectionJellyfinSettings(
                    enabled = false,
                    url = "",
                    username = "",
                    password = null,
                    apiToken = "",
                ),
            )
        } else {
            val normalizedUrl = ConnectionSourcePolicy.normalizeJellyfinUrl(jellyfinRawUrl)
            require(normalizedUrl.isNotBlank()) {
                androidx.core.content.ContextCompat.getContextForLanguage(context).getString(R.string.settings_jellyfin_invalid_url_example)
            }
            val submittedToken = submittedJellyfin.apiToken?.trim()
            val submittedPassword = submittedJellyfin.password
            val hasNewToken = !submittedToken.isNullOrBlank()
            val hasNewPassword = submittedPassword != null
            val existingMatches = beforeJellyfin.url == normalizedUrl &&
                beforeJellyfin.accessToken.isNotBlank() &&
                (submittedJellyfin.username.isBlank() || beforeJellyfin.username == submittedJellyfin.username.trim())
            if (!submittedJellyfin.enabled) {
                if (existingMatches && beforeJellyfin.enabled) {
                    resolvedJellyfinUserId = beforeJellyfin.userId
                    preparedSnapshot = snapshot.copy(
                        jellyfin = submittedJellyfin.copy(
                            enabled = true,
                            url = normalizedUrl,
                            username = beforeJellyfin.username,
                            password = null,
                            apiToken = null,
                        ),
                    )
                } else {
                    preparedSnapshot = snapshot.copy(
                        jellyfin = com.beeregg2001.komorebi.data.ConnectionJellyfinSettings(
                            enabled = false,
                            url = normalizedUrl,
                            username = "",
                            password = null,
                            apiToken = "",
                        ),
                    )
                }
            } else if (hasNewToken ||
                (hasNewPassword && (submittedPassword.isNotEmpty() || !existingMatches)) ||
                (!existingMatches && submittedJellyfin.username.isNotBlank())
            ) {
                val outcome = try {
                    authenticateJellyfinCredentials(
                        serverUrl = normalizedUrl,
                        username = submittedJellyfin.username,
                        password = submittedPassword.orEmpty(),
                        apiToken = submittedToken.orEmpty(),
                        submittedAccess = snapshot.headerProfiles,
                    )
                } catch (cancelled: kotlinx.coroutines.CancellationException) {
                    throw cancelled
                } catch (e: Exception) {
                    throw IllegalArgumentException(e.message ?: androidx.core.content.ContextCompat.getContextForLanguage(context).getString(R.string.settings_jellyfin_connection_failed))
                }
                resolvedJellyfinUserId = outcome.userId
                preparedSnapshot = snapshot.copy(
                    jellyfin = submittedJellyfin.copy(
                        url = outcome.url,
                        username = outcome.username,
                        password = null,
                        apiToken = outcome.accessToken,
                    ),
                )
            } else if (existingMatches && submittedToken == null) {
                resolvedJellyfinUserId = beforeJellyfin.userId
                preparedSnapshot = snapshot.copy(
                    jellyfin = submittedJellyfin.copy(
                        url = normalizedUrl,
                        username = beforeJellyfin.username,
                        password = null,
                        apiToken = null,
                    ),
                )
            } else {
                preparedSnapshot = snapshot.copy(
                    jellyfin = com.beeregg2001.komorebi.data.ConnectionJellyfinSettings(
                        enabled = false,
                        url = normalizedUrl,
                        username = "",
                        password = null,
                        apiToken = "",
                    ),
                )
            }
        }
        val active = _connectionSetupState.value.session ?: throw SetupExpiredException()
        val saved = settingsRepository.saveConnectionSettings(preparedSnapshot, jellyfinUserId = resolvedJellyfinUserId) {
            if (!active.accepts(active.token) || _connectionSetupState.value.session !== active) throw SetupExpiredException()
        }
        connectionConfigurationChanged(before, saved)
        if (before.jellyfin != saved.jellyfin || resolvedJellyfinUserId != null) {
            _dataRefreshRevision.value++
        }
        saved.copy(account = com.beeregg2001.komorebi.data.ConnectionAccountSettings(honomiSession.value?.userName))
    }

    fun startGeminiLocalServer(
        errorMessage: String = androidx.core.content.ContextCompat.getContextForLanguage(context).getString(R.string.settings_setup_page_open_error)
    ) {
        val session = _connectionSetupState.value.session
            ?: ConnectionSetupSession().also { _connectionSetupState.value = ConnectionSetupUiState(it) }
        _localIpAddress.value = getLocalIpAddress()

        viewModelScope.launch(Dispatchers.IO) {
            ktorServerMutex.withLock {
                if (!session.accepts(session.token) || _connectionSetupState.value.session !== session) {
                    return@withLock
                }
                if (ktorServer != null) return@withLock
                try {
                    ktorServer = embeddedServer(CIO, port = 8081) {
                        routing {
                            connectionSetupRoutes(
                                context = context,
                                session = { _connectionSetupState.value.session },
                                read = { settingsRepository.connectionSettings().copy(account = com.beeregg2001.komorebi.data.ConnectionAccountSettings(honomiSession.value?.userName)) },
                                save = { saveWebConnectionSettings(it) },
                                readAsset = { path -> context.assets.open(path).use { it.readBytes() } },
                                testSmb = { req ->
                                    val password = req.password ?: settingsRepository.storedSmbPassword(req.id)
                                    com.beeregg2001.komorebi.ui.video.smb.SmbConnectionTester.test(
                                        req.ip, req.port, req.user, password,
                                    )
                                },
                                testJellyfin = { req -> testJellyfinConnection(req) },
                                loginJellyfin = { req -> loginJellyfinFromSetup(req) },
                                logoutJellyfin = { logoutJellyfinFromSetup() },
                                startJellyfinQuick = { req -> startJellyfinQuickConnect(req.url, req.headerProfiles) },
                                pollJellyfinQuick = { quick -> pollJellyfinQuickConnect(quick) },
                            )
                            screensaverSetupRoutes(
                                session = { _connectionSetupState.value.session },
                                store = screensaverImageStore,
                                readAsset = { path -> context.assets.open(path).use { it.readBytes() } },
                            )
                            get("/") { call.respondText(getSetupHtml(), ContentType.Text.Html) }
                            post("/submit") {
                                val active = _connectionSetupState.value.session
                                if (active == null) { call.setupExpired(context); return@post }
                                try {
                                    active.authorized(call.request.headers["X-Setup-Token"]) {
                                        val form = call.receiveParameters()
                                        val key = form["api_key"].orEmpty()
                                        require(key.isNotBlank()) { "APIキーを入力してください。" }
                                        if (!active.accepts(active.token)) throw SetupExpiredException()
                                        settingsRepository.saveString(SettingsRepository.GEMINI_API_KEY, key)
                                    }
                                    call.respondText("保存しました。", ContentType.Text.Plain)
                                } catch (error: Exception) { call.setupFailure(context, error) }
                            }
                            connectionAccountRoutes(
                                context = context,
                                session = { _connectionSetupState.value.session },
                                account = { com.beeregg2001.komorebi.data.ConnectionAccountSettings(honomiSession.value?.userName) },
                                origin = {
                                    val config = settingsRepository.connectionSettings().sources.first { it.id == "KONOMITV" }
                                    require(config.host.isNotBlank()) { "KonomiTV の接続先を保存してからログインしてください。" }
                                    "${config.host}:${config.port}"
                                },
                                create = { createHonomiPairing().getOrThrow() },
                                poll = { pairing, active ->
                                    honomiAuthRepository.get().pollPairing(pairing) { active.accepts(active.token) }.getOrThrow()?.let {
                                        viewModelScope.launch { watchHistoryRepository.syncWithServer() }
                                        com.beeregg2001.komorebi.data.ConnectionAccountSettings(it.userName)
                                    }
                                },
                                logout = { logoutHonomi() },
                            )
                        }
                    }.start(wait = false)
                    Log.i("SettingsViewModel", "Started Local Server on port 8081")
                } catch (error: kotlinx.coroutines.CancellationException) {
                    throw error
                } catch (error: Exception) {
                    ktorServer = null
                    session.revoke()
                    if (_connectionSetupState.value.session === session) {
                        _connectionSetupState.value = com.beeregg2001.komorebi.setup.ConnectionSetupUiState(
                            error = errorMessage,
                        )
                    }
                    Log.e("SettingsViewModel", "Failed to start Local Server", error)
                }
            }
        }
    }

    fun stopGeminiLocalServer() {
        _connectionSetupState.value.session?.revoke()
        _connectionSetupState.value = com.beeregg2001.komorebi.setup.ConnectionSetupUiState()
        viewModelScope.launch(Dispatchers.IO) {
            ktorServerMutex.withLock {
                val stopping = ktorServer
                ktorServer = null
                stopping?.stop(gracePeriodMillis = 500, timeoutMillis = 1000)
                Log.i("SettingsViewModel", "Stopped Local Server")
            }
        }
    }

    override fun onCleared() {
        _connectionSetupState.value.session?.revoke()
        _connectionSetupState.value = com.beeregg2001.komorebi.setup.ConnectionSetupUiState()
        kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + Dispatchers.IO).launch {
            ktorServerMutex.withLock {
                val stopping = ktorServer
                ktorServer = null
                stopping?.stop(gracePeriodMillis = 0, timeoutMillis = 1000)
            }
        }
        super.onCleared()
    }

    private fun getLocalIpAddress(): String {
        try {
            val interfaces = java.net.NetworkInterface.getNetworkInterfaces()
            for (intf in interfaces) {
                for (addr in intf.inetAddresses) {
                    if (!addr.isLoopbackAddress && addr is java.net.Inet4Address) return addr.hostAddress
                        ?: ""
                }
            }
        } catch (e: Exception) {
        }
        return "127.0.0.1"
    }

    private fun getSetupHtml(): String {
        return """
            <!DOCTYPE html>
            <html lang="ja">
            <head><meta charset="UTF-8"><meta name="viewport" content="width=device-width, initial-scale=1.0"><title>AIコンシェルジュ設定</title>
                <style>body { font-family: sans-serif; background-color: #f0f2f5; display: flex; justify-content: center; padding: 20px; } .card { background: white; padding: 30px; border-radius: 12px; box-shadow: 0 4px 12px rgba(0,0,0,0.1); width: 100%; max-width: 500px;} h2 { color: #1a73e8; text-align: center; } .step { background: #e8f0fe; padding: 15px; border-radius: 8px; margin-bottom: 20px; } .btn { display: block; width: 100%; padding: 15px; background: #34a853; color: white; text-align: center; text-decoration: none; border-radius: 8px; font-weight: bold; font-size: 16px; margin-top: 10px; box-sizing: border-box; } input { width: 100%; padding: 15px; margin: 10px 0; border: 2px solid #ccc; border-radius: 8px; box-sizing: border-box; font-size: 16px; } button { width: 100%; padding: 15px; background: #1a73e8; color: white; border: none; border-radius: 8px; font-size: 16px; font-weight: bold; cursor: pointer; }</style>
            </head>
            <body>
                <div class="card"><h2>AIコンシェルジュ連携</h2>
                    <div class="step"><p><b>Step 1:</b> 以下のボタンからGoogle AI Studioを開き、APIキー(AIzaSy...)を作成してコピーしてください。</p><a href="https://aistudio.google.com/app/apikey" target="_blank" class="btn">GoogleからAPIキーを取得</a></div>
                    <div class="step"><p><b>Step 2:</b> コピーしたAPIキーを下に貼り付けて、送信ボタンを押してください。</p>
                        <form id="setup-form"><input type="password" name="api_key" placeholder="AIzaSy..." required><button type="submit">テレビに送信する</button></form><p id="result" role="status"></p>
                        <script>
                        const token = location.hash.slice(1);
                        const form = document.getElementById('setup-form');
                        const result = document.getElementById('result');
                        if (!token) { result.textContent = 'テレビで設定ページを開き直してください。'; form.querySelector('button').disabled = true; }
                        form.addEventListener('submit', async (event) => {
                            event.preventDefault(); const button = form.querySelector('button'); button.disabled = true;
                            try {
                                const response = await fetch('/submit', {method: 'POST', headers: {'X-Setup-Token': token}, body: new URLSearchParams(new FormData(form))});
                                if (!response.ok) { const error = await response.json(); throw new Error(error.message); }
                                result.textContent = await response.text();
                            } catch (error) { result.textContent = error.message || '保存できませんでした。再試行してください。'; }
                            finally { button.disabled = false; }
                        });
                        </script>
                    </div>
                </div>
            </body></html>
        """.trimIndent()
    }

}
