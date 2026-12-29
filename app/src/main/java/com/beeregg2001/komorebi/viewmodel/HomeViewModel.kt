package com.beeregg2001.komorebi.viewmodel

import android.os.Build
import android.util.Log
import androidx.annotation.RequiresApi
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.beeregg2001.komorebi.common.UrlBuilder
import com.beeregg2001.komorebi.data.HomeQuickShortcut
import com.beeregg2001.komorebi.data.HomeQuickShortcuts
import com.beeregg2001.komorebi.data.SettingsRepository
import com.beeregg2001.komorebi.data.util.toDeviceTime
import com.beeregg2001.komorebi.data.local.entity.LastChannelEntity
import com.beeregg2001.komorebi.data.mapper.KonomiDataMapper
import com.beeregg2001.komorebi.data.model.*
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinServerConfig
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinVodItem
import com.beeregg2001.komorebi.data.api.jellyfin.isReady
import com.beeregg2001.komorebi.data.api.jellyfin.toServerConfig
import com.beeregg2001.komorebi.data.profile.ProfileRepository
import com.beeregg2001.komorebi.data.profile.ProfileSessionCoordinator
import com.beeregg2001.komorebi.data.repository.AppContentStore
import com.beeregg2001.komorebi.data.repository.HomeSnapshotCache
import com.beeregg2001.komorebi.data.repository.KonomiRepository
import com.beeregg2001.komorebi.data.repository.EpgRepository
import com.beeregg2001.komorebi.data.repository.LauncherAppRepository
import com.beeregg2001.komorebi.data.repository.LastChannelRepository
import com.beeregg2001.komorebi.data.repository.LiveProvider
import com.beeregg2001.komorebi.data.repository.WatchHistoryRepository
import com.beeregg2001.komorebi.data.repository.jellyfin.JellyfinClientRepository
import com.beeregg2001.komorebi.data.repository.jellyfin.JellyfinVodMergePolicy
import com.beeregg2001.komorebi.util.AppUpdater
import com.beeregg2001.komorebi.util.SharedGson
import com.beeregg2001.komorebi.util.UpdateState
import com.google.gson.reflect.TypeToken
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel as CoroutineChannel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.time.LocalTime
import java.time.OffsetDateTime
import javax.inject.Inject

private val PINNED_SYSTEM_APP_PACKAGES = setOf("com.mitv.livetv")
private val STRING_LIST_TYPE = object : TypeToken<List<String>>() {}.type
private const val LAUNCHER_STARTUP_DEDUPE_MS = 3_000L
private const val GENRE_PICKUP_BACKGROUND_REFRESH_DELAY_MS = 2_500L
private const val HOME_REFRESH_MIN_INTERVAL_MS = 300_000L

/** Owned by the ViewModel, not by the Home composition removed during fullscreen playback. */
internal class HomeRefresh(
    private val scope: CoroutineScope,
    private val now: () -> Long = android.os.SystemClock::elapsedRealtime,
) {
    private var lastStart: Long? = null
    private var job: Job? = null
    private val loading = MutableStateFlow(false)
    val isLoading = loading.asStateFlow()

    fun invalidate() {
        lastStart = null
        job?.cancel()
        job = null
        loading.value = false
    }

    fun start(onlyIfStale: Boolean, refresh: suspend () -> Unit) {
        if (job?.isActive == true) return
        val time = now()
        if (onlyIfStale && lastStart?.let { time - it < HOME_REFRESH_MIN_INTERVAL_MS } == true) return
        lastStart = time
        val next = scope.launch(start = CoroutineStart.LAZY) {
            loading.value = true
            try {
                refresh()
            } finally {
                if (job === coroutineContext[Job]) loading.value = false
            }
        }
        job = next
        next.start()
    }
}

@RequiresApi(Build.VERSION_CODES.O)
@OptIn(FlowPreview::class)
@HiltViewModel
class HomeViewModel @Inject constructor(
    private val liveProvider: LiveProvider,
    private val konomiRepository: KonomiRepository,
    private val epgRepository: EpgRepository,
    private val settingsRepository: SettingsRepository,
    private val lastChannelRepository: LastChannelRepository,
    private val watchHistoryRepository: WatchHistoryRepository,
    private val launcherAppRepository: LauncherAppRepository,
    private val appUpdater: AppUpdater,
    private val nhkExclusionRepository: com.beeregg2001.komorebi.data.repository.NHKExclusionRepository,
    private val recordProvider: com.beeregg2001.komorebi.data.repository.RecordProvider,
    private val smbWatchHistoryStore: com.beeregg2001.komorebi.data.repository.SmbWatchHistoryStore,
    private val jellyfinClientRepository: JellyfinClientRepository,
    private val appContentStore: AppContentStore,
    private val homeSnapshotCache: HomeSnapshotCache,
    private val profileRepository: ProfileRepository,
    private val profileSessionCoordinator: ProfileSessionCoordinator,
) : ViewModel() {

    private val homeRefresh = HomeRefresh(viewModelScope)
    val isLoading: StateFlow<Boolean> = homeRefresh.isLoading

    val backendType: StateFlow<String> = settingsRepository.backendType
        .stateIn(viewModelScope, SharingStarted.Eagerly, "KONOMITV")

    val homeQuickShortcutsJson: StateFlow<String?> = settingsRepository.homeQuickShortcutsJson
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    private val jellyfinFeedLoader = JellyfinHomeFeedLoader(jellyfinClientRepository)

    val jellyfinConfig: StateFlow<JellyfinServerConfig> = settingsRepository.jellyfinSettings
        .map { it.toServerConfig() }
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.Eagerly, JellyfinServerConfig())

    val isJellyfinReady: StateFlow<Boolean> = jellyfinConfig
        .map { it.isReady }
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.Eagerly, false)

    private val _rawJellyfinResumeItems = MutableStateFlow<List<JellyfinVodItem>>(emptyList())
    private val _rawJellyfinLatestItems = MutableStateFlow<List<JellyfinVodItem>>(emptyList())
    private val _rawJellyfinRecentAudio = MutableStateFlow<List<JellyfinVodItem>>(emptyList())

    val jellyfinResumeItems: StateFlow<List<JellyfinVodItem>> = combine(
        _rawJellyfinResumeItems,
        appContentStore.recentRecordings,
        isJellyfinReady,
    ) { items, recorded, ready ->
        if (!ready) emptyList() else JellyfinVodMergePolicy.filterDuplicateJellyfinItems(items, recorded)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val jellyfinLatestItems: StateFlow<List<JellyfinVodItem>> = combine(
        _rawJellyfinLatestItems,
        appContentStore.recentRecordings,
        isJellyfinReady,
    ) { items, recorded, ready ->
        if (!ready) emptyList() else JellyfinVodMergePolicy.filterDuplicateJellyfinItems(items, recorded)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val jellyfinRecentAudio: StateFlow<List<JellyfinVodItem>> = combine(
        _rawJellyfinRecentAudio,
        isJellyfinReady,
    ) { items, ready ->
        if (!ready) emptyList() else items
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    fun getJellyfinImageUrl(
        itemId: String,
        imageType: String = "Primary",
        maxWidth: Int = 480,
        maxHeight: Int = 270,
    ): String = jellyfinClientRepository.getItemImageUrl(
        config = jellyfinConfig.value,
        itemId = itemId,
        imageType = imageType,
        maxWidth = maxWidth,
        maxHeight = maxHeight,
    )

    var lastClickedSection: String? = null
    var lastClickedItemId: String? = null
    internal var lastVideoCardFocus: com.beeregg2001.komorebi.navigation.VideoCardFocus? = null
    internal var lastVideoBannerFocus: com.beeregg2001.komorebi.navigation.VideoBannerFocus? = null

    private val _isFallbackTriggered = MutableStateFlow(false)
    val isFallbackTriggered: StateFlow<Boolean> = _isFallbackTriggered.asStateFlow()

    private val createdAtNanos = System.nanoTime()
    private val _rawLauncherApps = MutableStateFlow<List<LauncherApp>>(emptyList())
    private val launcherRefreshRequests = CoroutineChannel<Unit>(CoroutineChannel.CONFLATED)
    val launcherApps: StateFlow<List<LauncherApp>> = combine(
        _rawLauncherApps,
        settingsRepository.launcherAppOrder,
        settingsRepository.launcherAppHidden
    ) { apps, orderJson, hiddenJson ->
        val hidden = parseStringList(hiddenJson).toSet()
        val order = parseStringList(orderJson)
        val orderIndex = order.withIndex().associate { it.value to it.index }

        apps.filterNot { it.stableId in hidden }
            .sortedWith(
                compareBy<LauncherApp> { orderIndex[it.stableId] ?: Int.MAX_VALUE }
                    .thenBy(String.CASE_INSENSITIVE_ORDER) { it.label }
            )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val hiddenLauncherApps: StateFlow<List<LauncherApp>> = combine(
        _rawLauncherApps,
        settingsRepository.launcherAppOrder,
        settingsRepository.launcherAppHidden
    ) { apps, orderJson, hiddenJson ->
        val hidden = parseStringList(hiddenJson).toSet()
        val order = parseStringList(orderJson)
        val orderIndex = order.withIndex().associate { it.value to it.index }

        apps.filter { it.stableId in hidden }
            .sortedWith(
                compareBy<LauncherApp> { orderIndex[it.stableId] ?: Int.MAX_VALUE }
                    .thenBy(String.CASE_INSENSITIVE_ORDER) { it.label }
            )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    init {
        // This scan now publishes metadata/resource URIs only. Artwork itself is
        // decoded lazily and cached by Coil when a launcher card becomes visible.
        viewModelScope.launch {
            launcherAppRepository.observeLauncherApps(launcherRefreshRequests.receiveAsFlow())
                .collect { _rawLauncherApps.value = it }
        }
    }

    fun clearFocusMemory() {
        lastClickedSection = null
        lastClickedItemId = null
        lastVideoCardFocus = null
        lastVideoBannerFocus = null
    }

    fun refreshLauncherApps() {
        val elapsedMs = (System.nanoTime() - createdAtNanos) / 1_000_000L
        if (elapsedMs < LAUNCHER_STARTUP_DEDUPE_MS) return
        launcherRefreshRequests.trySend(Unit)
    }

    fun launchApp(app: LauncherApp): Boolean = launcherAppRepository.launch(app)

    fun launchInputSourcePicker(fallbackApp: LauncherApp?): Boolean =
        launcherAppRepository.launchInputSourcePicker(fallbackApp)

    fun launchSystemSettings(): Boolean = launcherAppRepository.launchSystemSettings()

    fun launchWifiSettings(): Boolean = launcherAppRepository.launchWifiSettings()

    fun launchAppDetails(app: LauncherApp): Boolean = launcherAppRepository.launchAppDetails(app)

    fun isPinnedSystemApp(app: LauncherApp): Boolean =
        app.packageName in PINNED_SYSTEM_APP_PACKAGES

    fun hideLauncherApp(app: LauncherApp) {
        viewModelScope.launch {
            val current = parseStringList(settingsRepository.launcherAppHidden.first())
            if (app.stableId !in current) {
                settingsRepository.saveString(
                    SettingsRepository.LAUNCHER_APP_HIDDEN,
                    SharedGson.instance.toJson(current + app.stableId)
                )
            }
        }
    }

    fun restoreLauncherApp(app: LauncherApp) {
        viewModelScope.launch {
            val current = parseStringList(settingsRepository.launcherAppHidden.first())
            settingsRepository.saveString(
                SettingsRepository.LAUNCHER_APP_HIDDEN,
                SharedGson.instance.toJson(current.filterNot { it == app.stableId })
            )
        }
    }

    fun moveLauncherApp(app: LauncherApp, delta: Int) {
        viewModelScope.launch {
            val visibleIds = launcherApps.value
                .filterNot { isPinnedSystemApp(it) }
                .map { it.stableId }
                .toMutableList()
            val currentIndex = visibleIds.indexOf(app.stableId)
            if (currentIndex == -1) return@launch
            val targetIndex = (currentIndex + delta).coerceIn(0, visibleIds.lastIndex)
            if (targetIndex == currentIndex) return@launch

            val item = visibleIds.removeAt(currentIndex)
            visibleIds.add(targetIndex, item)
            settingsRepository.saveString(
                SettingsRepository.LAUNCHER_APP_ORDER,
                SharedGson.instance.toJson(visibleIds)
            )
        }
    }

    fun showAllLauncherApps() {
        viewModelScope.launch {
            settingsRepository.saveString(SettingsRepository.LAUNCHER_APP_HIDDEN, "[]")
        }
    }

    fun updateHomeQuickShortcut(slotIndex: Int, shortcut: HomeQuickShortcut?, isTif: Boolean, channelId: String? = null) {
        viewModelScope.launch {
            val currentRaw = settingsRepository.homeQuickShortcutsJson.first()
            settingsRepository.saveHomeQuickShortcutsJson(HomeQuickShortcuts.updateRawSlot(currentRaw, slotIndex, shortcut, channelId, isTif))
        }
    }

    fun resetHomeQuickShortcuts() {
        viewModelScope.launch {
            settingsRepository.clearHomeQuickShortcuts()
        }
    }

    private fun parseStringList(json: String): List<String> =
        runCatching {
            SharedGson.instance.fromJson<List<String>>(json, STRING_LIST_TYPE) ?: emptyList()
        }.getOrDefault(emptyList())

    fun dismissFallbackWarning() {
        _isFallbackTriggered.value = false
    }

    private val _isWatchHistoryReady = MutableStateFlow(false)
    /** Local history has completed its current policy-filtered projection. */
    val isWatchHistoryReady: StateFlow<Boolean> = _isWatchHistoryReady.asStateFlow()
    private var lastWatchHistoryExclusionActive: Boolean? = null

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    val watchHistory: StateFlow<List<KonomiHistoryProgram>> =
        combine(
            combine(
                watchHistoryRepository.getLocalWatchHistory(),
                smbWatchHistoryStore.historyFlow,
                settingsRepository.smbTitleMode,
            ) { entities, smbItems, smbTitleModeStr ->
                Triple(entities, smbItems, smbTitleModeStr)
            },
            nhkExclusionRepository.state,
        ) { smbTriple, exclusion ->
            smbTriple to exclusion
        }.transformLatest { (smbTriple, exclusion) ->
            val (entities, smbItems, smbTitleModeStr) = smbTriple
            val smbTitleMode = com.beeregg2001.komorebi.data.smb.SmbTitleMode.fromKey(smbTitleModeStr)
            val policyChanged = lastWatchHistoryExclusionActive != exclusion.isActive
            // Keep the previous rows visible while this ordinary update projects,
            // but do not let a playback-return fallback mistake those rows for a
            // settled view of the freshly exited program.
            _isWatchHistoryReady.value = false
            if (!exclusion.isLoaded) {
                emit(emptyList())
                return@transformLatest
            }
            // A normal history write (including the program that just finished
            // playing) must not remove the row while the updated projection is
            // being calculated. Policy changes intentionally clear immediately.
            if (policyChanged) {
                _isWatchHistoryReady.value = false
                emit(emptyList())
            }
            if (!exclusion.isActive) {
                val fastProjection = withContext(Dispatchers.IO) {
                    val recordedFast = entities.map { entity -> KonomiDataMapper.toUiModel(entity) }
                    val smbHistory = smbWatchHistoryStore.toHistoryPrograms(smbItems, smbTitleMode)
                    (recordedFast + smbHistory).sortedByDescending { it.last_watched_at }
                }
                emit(fastProjection)
                emit(withContext(Dispatchers.IO) {
                    val recordedHistory = entities.map { entity ->
                        val recordedProgram = recordProvider.getRecordedProgram(entity.id).getOrNull()
                        KonomiDataMapper.toUiModel(entity).copy(channel = recordedProgram?.channel)
                    }
                    val smbHistory = smbWatchHistoryStore.toHistoryPrograms(smbItems, smbTitleMode)
                    (recordedHistory + smbHistory).sortedByDescending { it.last_watched_at }
                })
            } else {
                emit(withContext(Dispatchers.IO) {
                    val recordedHistory = entities.mapNotNull { entity ->
                        val recordedProgram = recordProvider.getRecordedProgram(entity.id).getOrNull()
                        if (recordedProgram == null || nhkExclusionRepository.isExcluded(recordedProgram)) {
                            null
                        } else {
                            KonomiDataMapper.toUiModel(entity).copy(channel = recordedProgram.channel)
                        }
                    }
                    val smbHistory = smbWatchHistoryStore.toHistoryPrograms(smbItems, smbTitleMode)
                    (recordedHistory + smbHistory).sortedByDescending { it.last_watched_at }
                })
            }
            lastWatchHistoryExclusionActive = exclusion.isActive
            _isWatchHistoryReady.value = true
        }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    /** N〇K除外モードの ON/OFF 切替を UI が検知できるようにする（常時配信はしない）。 */
    val isNhkExclusionActive: StateFlow<Boolean> = nhkExclusionRepository.state
        .map { it.isActive }
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)

    val lastWatchedChannelFlow: StateFlow<List<Channel>> = combine(
        watchHistoryRepository.getLastChannels(), nhkExclusionRepository.state,
    ) { entities, exclusion ->
            if (!exclusion.isLoaded) emptyList() else entities.map { entity ->
                Channel(
                    id = entity.channelId, name = entity.name, type = entity.type,
                    channelNumber = entity.channelNumber ?: "", displayChannelId = entity.channelId,
                    networkId = entity.networkId, serviceId = entity.serviceId,
                    isWatchable = true, isDisplay = true, programPresent = null,
                    programFollowing = null, remocon_Id = 0
                )
            }.filterNot(nhkExclusionRepository::isExcluded)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val pickupGenreLabel = settingsRepository.homePickupGenre
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), "アニメ")

    val excludePaidBroadcasts = settingsRepository.excludePaidBroadcasts
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), "OFF")

    val pickupTimeSetting = settingsRepository.homePickupTime
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), "自動")

    val homeSectionVisibility = settingsRepository.homeSectionVisibility
        .stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(5000),
            com.beeregg2001.komorebi.data.HomeSectionVisibility(),
        )

    private val _genrePickupPrograms = MutableStateFlow<List<Pair<EpgProgram, String>>>(emptyList())
    val genrePickupPrograms: StateFlow<List<Pair<EpgProgram, String>>> = combine(
        _genrePickupPrograms, nhkExclusionRepository.state,
    ) { programs, exclusion ->
        if (!exclusion.isLoaded) emptyList() else programs.filterNot { nhkExclusionRepository.isExcludedChannelId(it.first.channel_id) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _genrePickupTimeSlot = MutableStateFlow("夜")
    val genrePickupTimeSlot: StateFlow<String> = _genrePickupTimeSlot.asStateFlow()

    private val _sharedEpgData = MutableStateFlow<List<EpgChannelWrapper>>(emptyList())

    val updateState: StateFlow<UpdateState> = appUpdater.updateState

    private var lastBackendHealthCheckMillis = 0L
    private var genrePickupJob: Job? = null
    private var jellyfinRefreshJob: Job? = null

    fun getHotChannels(liveRows: List<LiveRowState>): List<UiChannelState> {
        return liveRows.flatMap { it.channels }
            .filter { !it.channel.is_subchannel }
            .filter { (it.jikkyoForce ?: 0) > 0 }
            .sortedByDescending { it.jikkyoForce }
            .take(5)
    }

    fun getUpcomingReserves(reserves: List<ReserveItem>): List<ReserveItem> {
        val now = OffsetDateTime.now()
        return reserves.filter {
            val start = runCatching { OffsetDateTime.parse(it.program.startTime) }.getOrNull()
            start != null && start.isAfter(now)
        }.sortedBy { it.program.startTime }.take(5)
    }

    fun updateEpgData(data: List<EpgChannelWrapper>) {
        _sharedEpgData.value = data
    }

    private fun fetchAllTypeGenrePickup() {
        // Room/JSON flows for three broadcast types resume into this parent scope.
        // Keep flattening and list construction off the UI thread as well as the
        // filtering below; this job starts shortly after app launch.
        genrePickupJob?.cancel()
        genrePickupJob = viewModelScope.launch(Dispatchers.Default) {
            val backend = settingsRepository.backendType.first()
            val genre = settingsRepository.homePickupGenre.first()
            val timeSetting = settingsRepository.homePickupTime.first()
            val isExcludePaid = backend != "TIF" && settingsRepository.excludePaidBroadcasts.first() == "ON"

            val now = OffsetDateTime.now()
            val startSearch = now.minusHours(1)
            val endSearch = now.plusHours(24)

            val types = if (backend == "TIF") listOf("GR", "BS", "CS", "TV") else listOf("GR", "BS", "CS")
            val cacheKey = "$backend|$genre|$timeSetting|$isExcludePaid"

            var usedSnapshot = false
            if (_genrePickupPrograms.value.isEmpty()) {
                homeSnapshotCache.loadGenrePickup(cacheKey)?.let { snapshot ->
                    val freshItems = snapshot.items.mapNotNull { item ->
                        val start = runCatching { OffsetDateTime.parse(item.program.start_time) }.getOrNull()
                        if (start != null && start.isAfter(now)) item.program to item.channelName else null
                    }
                    if (freshItems.isNotEmpty() && _genrePickupPrograms.value.isEmpty()) {
                        _genrePickupTimeSlot.value = snapshot.timeSlot
                        _genrePickupPrograms.value = freshItems
                        usedSnapshot = true
                    }
                }
            }

            // When a valid snapshot already populated Home, defer the full multi-band
            // EPG scan so it does not compete with first-frame composition on low-end TVs.
            if (usedSnapshot) {
                delay(GENRE_PICKUP_BACKGROUND_REFRESH_DELAY_MS)
            }

            val genreCandidates = mutableListOf<Pair<EpgProgram, String>>()

            // Process one broadcast type at a time and discard its full EPG graph
            // immediately after extracting the small Home-screen result.  Expanding
            // GR/BS/CS concurrently caused a >200 MB allocation spike on 32-bit TVs.
            for (type in types) {
                val typePrograms = epgRepository.getEpgDataStream(startSearch, endSearch, type)
                    .take(1)
                    .map { it.getOrNull() ?: emptyList() }
                    .firstOrNull() ?: emptyList()

                genreCandidates += filterGenrePickup(
                    typePrograms,
                    genre,
                    timeSetting,
                    isExcludePaid,
                )
            }

            if (settingsRepository.backendType.first() != backend) return@launch
            val picked = genreCandidates
                .sortedBy { it.first.start_time }
                .take(15)
            _genrePickupPrograms.value = picked
            homeSnapshotCache.saveGenrePickup(
                cacheKey = cacheKey,
                timeSlot = _genrePickupTimeSlot.value,
                items = picked,
            )
        }
    }

    private suspend fun filterGenrePickup(
        allPrograms: List<EpgChannelWrapper>,
        genre: String,
        timeSetting: String,
        isExcludePaid: Boolean
    ): List<Pair<EpgProgram, String>> = withContext(Dispatchers.Default) {
        if (allPrograms.isEmpty()) return@withContext emptyList()

        val now = OffsetDateTime.now()
        val actualTimeSlot = if (timeSetting == "自動") {
            val h = now.hour
            if (h in 5..10) "朝" else if (h in 11..17) "昼" else "夜"
        } else {
            timeSetting
        }
        _genrePickupTimeSlot.value = actualTimeSlot

        allPrograms.flatMap { wrapper ->
            wrapper.programs.map { it to wrapper.channel.name }
        }.filter { (prog, _) ->
            val isGenre = prog.genres?.any { it.major.contains(genre) } == true
            if (!isGenre) return@filter false

            val isFreeCheckOk = if (isExcludePaid) prog.is_free else true
            if (!isFreeCheckOk) return@filter false

            val start = runCatching { OffsetDateTime.parse(prog.start_time) }.getOrNull()
                ?: return@filter false

            val t = start.toDeviceTime().toLocalTime()
            val isTimeMatch = when (actualTimeSlot) {
                "朝" -> !t.isBefore(LocalTime.of(5, 0)) && t.isBefore(LocalTime.of(11, 0))
                "昼" -> !t.isBefore(LocalTime.of(11, 0)) && t.isBefore(LocalTime.of(18, 0))
                else -> !t.isBefore(LocalTime.of(18, 0)) || t.isBefore(LocalTime.of(5, 0))
            }

            val isWithin24Hours = start.isBefore(now.plusHours(24))

            isTimeMatch && start.isAfter(now) && isWithin24Hours
        }.sortedBy { it.first.start_time }.take(15)
    }

    private suspend fun performBackendHealthCheck() {
        val currentBackend = settingsRepository.backendType.first()

        if (currentBackend == "KONOMITV") return
        val now = System.currentTimeMillis()
        if (now - lastBackendHealthCheckMillis < 60_000L) return
        lastBackendHealthCheckMillis = now

        try {
            liveProvider.getChannels()
            Log.i("Komorebi_Failsafe", "Health check passed for backend: $currentBackend")
        } catch (e: Throwable) {
            if (e is CancellationException) throw e
            Log.e("Komorebi_Failsafe", "Health check FAILED for backend: $currentBackend", e)
            _isFallbackTriggered.value = true
            Log.w(
                "Komorebi_Failsafe",
                "Backend health check failed. Showing warning without overwriting settings."
            )
        }
    }

    init {
        viewModelScope.launch {
            settingsRepository.homeSource.drop(1).collect { source ->
                homeRefresh.invalidate()
                genrePickupJob?.cancel()
                _genrePickupPrograms.value = emptyList()
                _sharedEpgData.value = emptyList()
                lastBackendHealthCheckMillis = 0L
                if (source.profileId == watchHistoryRepository.activeProfileId.value) refreshHomeData()
            }
        }
        viewModelScope.launch {
            combine(
                pickupGenreLabel,
                pickupTimeSetting,
                excludePaidBroadcasts
            ) { genre, time, excludePaid ->
                listOf(genre, time, excludePaid)
            }
                .distinctUntilChanged()
                .debounce(1500L)
                .collectLatest {
                    fetchAllTypeGenrePickup()
                }
        }

        // ★ 修正: バックエンドのヘルスチェックも、UIが立ち上がってから（1.5秒後）実行
        viewModelScope.launch {
            delay(1500)
            performBackendHealthCheck()
        }

        viewModelScope.launch {
            jellyfinConfig.collectLatest { config ->
                val activeProfileId = profileRepository.activeProfileId.value
                if (!config.isReady) {
                    jellyfinRefreshJob?.cancel()
                    _rawJellyfinResumeItems.value = emptyList()
                    _rawJellyfinLatestItems.value = emptyList()
                    _rawJellyfinRecentAudio.value = emptyList()
                    homeSnapshotCache.clearJellyfinFeed(activeProfileId)
                } else {
                    if (_rawJellyfinResumeItems.value.isEmpty() &&
                        _rawJellyfinLatestItems.value.isEmpty() &&
                        _rawJellyfinRecentAudio.value.isEmpty()
                    ) {
                        homeSnapshotCache.loadJellyfinFeed(config, activeProfileId)?.let { snapshot ->
                            _rawJellyfinResumeItems.value = snapshot.resumeItems
                            _rawJellyfinLatestItems.value = snapshot.latestItems
                            _rawJellyfinRecentAudio.value = snapshot.recentAudioItems
                        }
                    }
                    refreshJellyfinHomeContent(force = true)
                }
            }
        }

        viewModelScope.launch {
            profileSessionCoordinator.profileSwitchEvents.collect { event ->
                jellyfinRefreshJob?.cancel()
                _rawJellyfinResumeItems.value = emptyList()
                _rawJellyfinLatestItems.value = emptyList()
                _rawJellyfinRecentAudio.value = emptyList()
                clearFocusMemory()
                if (event.konomiServerChanged) {
                    genrePickupJob?.cancel()
                    _genrePickupPrograms.value = emptyList()
                    _sharedEpgData.value = emptyList()
                }
                homeRefresh.invalidate()
                refreshHomeData()
                refreshJellyfinHomeContent(force = true)
            }
        }
    }

    fun refreshJellyfinHomeContent(force: Boolean = false) {
        if (!force && jellyfinRefreshJob?.isActive == true) return
        if (force) jellyfinRefreshJob?.cancel()
        jellyfinRefreshJob = viewModelScope.launch {
            val activeProfileId = profileRepository.activeProfileId.value
            val config = settingsRepository.jellyfinSettingsSnapshot().toServerConfig()
            if (!config.isReady) {
                _rawJellyfinResumeItems.value = emptyList()
                _rawJellyfinLatestItems.value = emptyList()
                _rawJellyfinRecentAudio.value = emptyList()
                return@launch
            }
            try {
                val raw = jellyfinFeedLoader.fetchRawFeed(config)
                if (profileRepository.activeProfileId.value != activeProfileId ||
                    settingsRepository.jellyfinSettingsSnapshot().toServerConfig() != config
                ) return@launch
                _rawJellyfinResumeItems.value = raw.resumeItems
                _rawJellyfinLatestItems.value = raw.latestItems
                _rawJellyfinRecentAudio.value = raw.recentAudioItems
                homeSnapshotCache.saveJellyfinFeed(
                    config = config,
                    resumeItems = raw.resumeItems,
                    latestItems = raw.latestItems,
                    recentAudioItems = raw.recentAudioItems,
                    profileId = activeProfileId,
                )
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                Log.w("HomeViewModel", "Failed to refresh Jellyfin home content", e)
            }
        }
    }

    fun startUpdateDownload(apkUrl: String) {
        viewModelScope.launch {
            appUpdater.downloadAndInstallUpdate(apkUrl)
        }
    }

    fun checkForUpdatesAutomatically() {
        viewModelScope.launch {
            appUpdater.checkForUpdates(settingsRepository.receiveBetaUpdates.first())
        }
    }

    fun dismissUpdate() {
        appUpdater.resetState()
    }

    fun dismissAutomaticUpdate(update: UpdateState.UpdateAvailable) {
        appUpdater.dismissAutomaticUpdate(update)
    }

    fun isHonomiLoggedIn(): Boolean = watchHistoryRepository.isHonomiLoggedIn()

    fun clearAllWatchHistory(
        includeCloud: Boolean,
        onComplete: (Result<Unit>) -> Unit = {}
    ) {
        viewModelScope.launch {
            val result = try {
                val repoResult = watchHistoryRepository.clearWatchHistory(includeCloud = includeCloud)
                smbWatchHistoryStore.clearAll()
                repoResult
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                Result.failure(e)
            }
            onComplete(result)
        }
    }

    fun deleteWatchHistoryItem(historyItem: KonomiHistoryProgram) {
        viewModelScope.launch {
            if (historyItem.smbPath != null) {
                smbWatchHistoryStore.removeByPath(historyItem.smbPath)
            } else {
                val programId = historyItem.program.id.toIntOrNull()
                    ?: historyItem.videoId?.takeIf { it > 0 }
                if (programId != null) {
                    watchHistoryRepository.deleteWatchHistory(programId)
                }
            }
        }
    }

    fun refreshHomeDataIfStale() = refreshHomeData(onlyIfStale = true)

    fun refreshHomeData(onlyIfStale: Boolean = false) {
        val profileId = watchHistoryRepository.activeProfileId.value
        homeRefresh.start(onlyIfStale) {
            try {
                val source = settingsRepository.homeSource.first()
                if (source.profileId != profileId) return@start
                val backend = source.backend
                coroutineScope {
                    launch { performBackendHealthCheck() }
                    if (backend == "KONOMITV" || backend == "MIRAKURUN_ONLY") {
                        launch {
                            try {
                                konomiRepository.getWatchHistory().onSuccess { apiHistoryList ->
                                    val programIds =
                                        apiHistoryList.mapNotNull { it.program.id.toIntOrNull() }
                                    val existingEntitiesMap =
                                        watchHistoryRepository.getHistoryEntitiesByIds(programIds, profileId)
                                            .associateBy { it.id }
                                    val entitiesToSave = apiHistoryList.mapNotNull { history ->
                                        val programId =
                                            history.program.id.toIntOrNull() ?: return@mapNotNull null
                                        val existingEntity = existingEntitiesMap[programId]
                                        var newEntity = KonomiDataMapper.toEntity(history)
                                        if (existingEntity != null) {
                                            newEntity = newEntity.copy(
                                                videoId = existingEntity.videoId,
                                                tileColumns = existingEntity.tileColumns,
                                                tileRows = existingEntity.tileRows,
                                                tileInterval = existingEntity.tileInterval,
                                                tileWidth = existingEntity.tileWidth,
                                                tileHeight = existingEntity.tileHeight
                                            )
                                        }
                                        newEntity
                                    }
                                    if (entitiesToSave.isNotEmpty() && settingsRepository.homeSource.first() == source) {
                                        watchHistoryRepository.saveAllToLocalHistory(entitiesToSave, profileId)
                                    }
                                }
                            } catch (e: Exception) {
                                if (e is CancellationException) throw e
                                Log.w("HomeViewModel", "Failed to sync KonomiTV watch history. Skipping.", e)
                            }
                        }
                        launch {
                            try {
                                watchHistoryRepository.refreshHistoryFromApi()
                            } catch (e: Exception) {
                                if (e is CancellationException) throw e
                                Log.w("HomeViewModel", "Failed to refresh synced watch history. Skipping.", e)
                            }
                        }
                        launch {
                            try {
                                konomiRepository.refreshUser()
                            } catch (e: Exception) {
                                if (e is CancellationException) throw e
                                Log.w("HomeViewModel", "Failed to refresh user profile. Skipping.", e)
                            }
                        }
                    }
                }

                fetchAllTypeGenrePickup()
                refreshJellyfinHomeContent(force = false)
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                Log.e("HomeViewModel", "Error refreshing home data", e)
            }
        }
    }

    fun saveLastChannel(channel: Channel) {
        val networkId = channel.networkId ?: if (channel.id.startsWith("tif:")) 0L else return
        val serviceId = channel.serviceId ?: if (channel.id.startsWith("tif:")) 0L else return
        viewModelScope.launch {
            lastChannelRepository.saveLastChannel(
                LastChannelEntity(
                    channelId = channel.id, name = channel.name, type = channel.type,
                    channelNumber = channel.channelNumber, networkId = networkId,
                    serviceId = serviceId, updatedAt = System.currentTimeMillis()
                )
            )
        }
    }

    fun clearLastChannelHistory() {
        viewModelScope.launch {
            try {
                lastChannelRepository.clearLastChannels()
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                Log.e("HomeViewModel", "Failed to clear last channels", e)
            }
        }
    }
}

internal class JellyfinHomeFeedLoader(
    private val repository: JellyfinClientRepository,
) {
    data class RawFeed(
        val resumeItems: List<JellyfinVodItem>,
        val latestItems: List<JellyfinVodItem>,
        val recentAudioItems: List<JellyfinVodItem> = emptyList(),
    )

    suspend fun fetchRawFeed(
        config: JellyfinServerConfig,
        limit: Int = 20,
    ): RawFeed = coroutineScope {
        if (!config.isReady) {
            return@coroutineScope RawFeed(emptyList(), emptyList(), emptyList())
        }
        val resumeDeferred = async {
            repository.getResumeItems(config, limit = limit).getOrDefault(emptyList())
        }
        val latestDeferred = async {
            repository.getLatestItems(config, limit = limit).getOrDefault(emptyList())
        }
        val recentAudioDeferred = async {
            repository.getRecentlyPlayedAudio(config, limit = limit).getOrDefault(emptyList())
        }
        RawFeed(
            resumeItems = resumeDeferred.await(),
            latestItems = latestDeferred.await(),
            recentAudioItems = recentAudioDeferred.await(),
        )
    }

    companion object {
        fun mergeAndDeduplicate(
            raw: RawFeed,
            recordedPrograms: List<RecordedProgram>,
            limit: Int = 20,
        ): List<JellyfinVodItem> {
            val dedupResume = JellyfinVodMergePolicy.filterDuplicateJellyfinItems(
                raw.resumeItems,
                recordedPrograms,
            )
            val dedupLatest = JellyfinVodMergePolicy.filterDuplicateJellyfinItems(
                raw.latestItems,
                recordedPrograms,
            )
            return (dedupResume + dedupLatest).distinctBy { it.id }.take(limit)
        }
    }
}
