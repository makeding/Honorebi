package com.beeregg2001.komorebi.data.repository.settings

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import com.beeregg2001.komorebi.data.ConnectionSourcePolicy
import com.beeregg2001.komorebi.data.HomeSection
import com.beeregg2001.komorebi.data.HomeSectionVisibility
import com.beeregg2001.komorebi.data.SettingsRepository
import com.beeregg2001.komorebi.data.api.interceptor.CloudflareAccessConfiguration
import com.beeregg2001.komorebi.data.profile.DEFAULT_OWNER_PROFILE_ID
import com.beeregg2001.komorebi.data.profile.ProfileRegistry
import com.beeregg2001.komorebi.data.profile.ProfileUiPreferences
import com.beeregg2001.komorebi.data.profile.UserProfile
import com.beeregg2001.komorebi.data.toJellyfinSettingsSnapshot
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

internal val homeSectionBooleanKeys = listOf(
    SettingsRepository.HOME_SHOW_HISTORY,
    SettingsRepository.HOME_SHOW_RECENT_RECORDINGS,
    SettingsRepository.HOME_SHOW_JELLYFIN_VIDEOS,
    SettingsRepository.HOME_SHOW_JELLYFIN_AUDIO,
    SettingsRepository.HOME_SHOW_LAST_WATCHED,
    SettingsRepository.HOME_SHOW_HOT_CHANNELS,
    SettingsRepository.HOME_SHOW_PICKUP,
    SettingsRepository.HOME_SHOW_UPCOMING_RESERVES,
)

internal val uiPreferenceBooleanKeys = homeSectionBooleanKeys + SettingsRepository.HIDE_APPS_TAB

internal fun MutablePreferences.applyProfileProjectionToPrefs(
    profile: UserProfile,
    registry: ProfileRegistry,
) {
    this[SettingsRepository.ACTIVE_PROFILE_ID] = profile.id
    this[SettingsRepository.ACTIVE_PROFILE_IS_OWNER] = profile.isOwner

    val (resolvedKonomiIp, resolvedKonomiPort) = profile.honomiAccount.resolveEndpoint(
        sharedIp = registry.sharedKonomiIp,
        sharedPort = registry.sharedKonomiPort,
    )
    if (resolvedKonomiIp.isBlank() || resolvedKonomiIp == ConnectionSourcePolicy.KONOMI_PLACEHOLDER) {
        remove(SettingsRepository.KONOMI_IP)
    } else {
        this[SettingsRepository.KONOMI_IP] = resolvedKonomiIp
    }
    this[SettingsRepository.KONOMI_PORT] = resolvedKonomiPort.ifBlank { "7000" }
    this[SettingsRepository.HONOMI_USE_SHARED_SERVER] = profile.honomiAccount.useSharedServer
    val honomiHeaderId = profile.honomiAccount.customHeaderProfileId?.takeIf { it.isNotBlank() }
    if (honomiHeaderId == null) remove(SettingsRepository.HONOMI_CUSTOM_HEADER_PROFILE_ID)
    else this[SettingsRepository.HONOMI_CUSTOM_HEADER_PROFILE_ID] = honomiHeaderId
    this[SettingsRepository.HONOMI_SESSION_EXPIRED] = profile.honomiAccount.sessionExpired

    val resolvedJfUrl = ConnectionSourcePolicy.normalizeJellyfinUrl(
        profile.jellyfinAccount.resolveUrl(registry.sharedJellyfinUrl),
    )
    this[SettingsRepository.JELLYFIN_USE_SHARED_SERVER] = profile.jellyfinAccount.useSharedServer
    val jfHeaderId = profile.jellyfinAccount.customHeaderProfileId?.takeIf { it.isNotBlank() }
    if (jfHeaderId == null) remove(SettingsRepository.JELLYFIN_CUSTOM_HEADER_PROFILE_ID)
    else this[SettingsRepository.JELLYFIN_CUSTOM_HEADER_PROFILE_ID] = jfHeaderId
    this[SettingsRepository.JELLYFIN_ENABLED] = profile.jellyfinAccount.enabled
    if (resolvedJfUrl.isBlank()) remove(SettingsRepository.JELLYFIN_URL) else this[SettingsRepository.JELLYFIN_URL] = resolvedJfUrl
    if (profile.jellyfinAccount.username.isBlank()) remove(SettingsRepository.JELLYFIN_USERNAME) else this[SettingsRepository.JELLYFIN_USERNAME] = profile.jellyfinAccount.username
    if (profile.jellyfinAccount.userId.isBlank()) remove(SettingsRepository.JELLYFIN_USER_ID) else this[SettingsRepository.JELLYFIN_USER_ID] = profile.jellyfinAccount.userId
    if (profile.jellyfinAccount.accessToken.isBlank()) remove(SettingsRepository.JELLYFIN_ACCESS_TOKEN) else this[SettingsRepository.JELLYFIN_ACCESS_TOKEN] = profile.jellyfinAccount.accessToken
    if (profile.jellyfinAccount.deviceId.isBlank()) remove(SettingsRepository.JELLYFIN_DEVICE_ID) else this[SettingsRepository.JELLYFIN_DEVICE_ID] = profile.jellyfinAccount.deviceId
    this[SettingsRepository.JELLYFIN_SESSION_EXPIRED] = profile.jellyfinAccount.sessionExpired

    val ui = profile.preferences
    if (ui.appTheme == null) remove(SettingsRepository.APP_THEME) else this[SettingsRepository.APP_THEME] = ui.appTheme
    if (ui.startupTab == null) remove(SettingsRepository.STARTUP_TAB) else this[SettingsRepository.STARTUP_TAB] = ui.startupTab
    val homeVis = ui.homeSectionVisibility
    if (homeVis == null) {
        uiPreferenceBooleanKeys.filter { it != SettingsRepository.HIDE_APPS_TAB }.forEach { remove(it) }
    } else {
        this[SettingsRepository.HOME_SHOW_HISTORY] = homeVis.showHistory
        this[SettingsRepository.HOME_SHOW_RECENT_RECORDINGS] = homeVis.showRecentRecordings
        this[SettingsRepository.HOME_SHOW_JELLYFIN_VIDEOS] = homeVis.showJellyfinVideos
        this[SettingsRepository.HOME_SHOW_JELLYFIN_AUDIO] = homeVis.showJellyfinAudio
        this[SettingsRepository.HOME_SHOW_LAST_WATCHED] = homeVis.showLastWatched
        this[SettingsRepository.HOME_SHOW_HOT_CHANNELS] = homeVis.showHotChannels
        this[SettingsRepository.HOME_SHOW_PICKUP] = homeVis.showPickup
        this[SettingsRepository.HOME_SHOW_UPCOMING_RESERVES] = homeVis.showUpcomingReserves
    }
    if (ui.homeQuickShortcutsJson == null) remove(SettingsRepository.HOME_QUICK_SHORTCUTS) else this[SettingsRepository.HOME_QUICK_SHORTCUTS] = ui.homeQuickShortcutsJson
    if (ui.homePickupGenre == null) remove(SettingsRepository.HOME_PICKUP_GENRE) else this[SettingsRepository.HOME_PICKUP_GENRE] = ui.homePickupGenre
    if (ui.homePickupTime == null) remove(SettingsRepository.HOME_PICKUP_TIME) else this[SettingsRepository.HOME_PICKUP_TIME] = ui.homePickupTime
    if (ui.defaultRecordListView == null) remove(SettingsRepository.DEFAULT_RECORD_LIST_VIEW) else this[SettingsRepository.DEFAULT_RECORD_LIST_VIEW] = ui.defaultRecordListView
    if (ui.hideAppsTab == null) remove(SettingsRepository.HIDE_APPS_TAB) else this[SettingsRepository.HIDE_APPS_TAB] = ui.hideAppsTab
}

internal fun Preferences.toProfileUiPreferences(): ProfileUiPreferences {
    val hasHomeSectionKeys = homeSectionBooleanKeys.any { contains(it) }
    val homeVis = if (hasHomeSectionKeys) {
        HomeSectionVisibility(
            showHistory = this[SettingsRepository.HOME_SHOW_HISTORY] ?: HomeSection.HISTORY.defaultEnabled,
            showRecentRecordings = this[SettingsRepository.HOME_SHOW_RECENT_RECORDINGS] ?: HomeSection.RECENT_RECORDINGS.defaultEnabled,
            showJellyfinVideos = this[SettingsRepository.HOME_SHOW_JELLYFIN_VIDEOS] ?: HomeSection.JELLYFIN_VIDEOS.defaultEnabled,
            showJellyfinAudio = this[SettingsRepository.HOME_SHOW_JELLYFIN_AUDIO] ?: HomeSection.JELLYFIN_AUDIO.defaultEnabled,
            showLastWatched = this[SettingsRepository.HOME_SHOW_LAST_WATCHED] ?: HomeSection.LAST_WATCHED.defaultEnabled,
            showHotChannels = this[SettingsRepository.HOME_SHOW_HOT_CHANNELS] ?: HomeSection.HOT_CHANNELS.defaultEnabled,
            showPickup = this[SettingsRepository.HOME_SHOW_PICKUP] ?: HomeSection.PICKUP.defaultEnabled,
            showUpcomingReserves = this[SettingsRepository.HOME_SHOW_UPCOMING_RESERVES] ?: HomeSection.UPCOMING_RESERVES.defaultEnabled,
        )
    } else {
        null
    }
    return ProfileUiPreferences(
        appTheme = this[SettingsRepository.APP_THEME],
        startupTab = this[SettingsRepository.STARTUP_TAB],
        homeSectionVisibility = homeVis,
        homeQuickShortcutsJson = this[SettingsRepository.HOME_QUICK_SHORTCUTS],
        homePickupGenre = this[SettingsRepository.HOME_PICKUP_GENRE],
        homePickupTime = this[SettingsRepository.HOME_PICKUP_TIME],
        defaultRecordListView = this[SettingsRepository.DEFAULT_RECORD_LIST_VIEW],
        hideAppsTab = this[SettingsRepository.HIDE_APPS_TAB],
    )
}

internal class ProfileProjectionStore(
    private val dataStore: DataStore<Preferences>,
    private val mutex: Mutex,
    private val buildNetworkConfig: (Preferences) -> CloudflareAccessConfiguration,
    private val awaitNetworkConfig: suspend (CloudflareAccessConfiguration) -> Unit,
) {
    suspend fun applyProfileProjection(
        profile: UserProfile,
        registry: ProfileRegistry,
    ): CloudflareAccessConfiguration = mutex.withLock {
        val saved = dataStore.edit { settings ->
            settings.applyProfileProjectionToPrefs(profile, registry)
            settings[HEADER_PROFILES_REVISION] = (settings[HEADER_PROFILES_REVISION] ?: 0L) + 1L
        }.let(buildNetworkConfig)
        awaitNetworkConfig(saved)
        saved
    }

    suspend fun setActiveProfileOwnerFlag(isOwner: Boolean) {
        dataStore.edit { settings ->
            settings[SettingsRepository.ACTIVE_PROFILE_IS_OWNER] = isOwner
        }
    }

    suspend fun markLegacyProfileMigrationActive(
        profileId: String = DEFAULT_OWNER_PROFILE_ID,
        isOwner: Boolean = true,
    ) = mutex.withLock {
        val saved = dataStore.edit { settings ->
            settings[SettingsRepository.ACTIVE_PROFILE_ID] = profileId
            settings[SettingsRepository.ACTIVE_PROFILE_IS_OWNER] = isOwner
            settings[SettingsRepository.HONOMI_USE_SHARED_SERVER] = true
            settings.remove(SettingsRepository.HONOMI_CUSTOM_HEADER_PROFILE_ID)
            settings[SettingsRepository.JELLYFIN_USE_SHARED_SERVER] = true
            settings.remove(SettingsRepository.JELLYFIN_CUSTOM_HEADER_PROFILE_ID)
        }.let(buildNetworkConfig)
        awaitNetworkConfig(saved)
    }

    suspend fun captureCurrentProfileUiPreferences(): ProfileUiPreferences =
        dataStore.data.first().toProfileUiPreferences()

    suspend fun readLegacyProfileMigrationSeed(): SettingsRepository.LegacyProfileMigrationSeed {
        val prefs = dataStore.data.first()
        val konomiIp = prefs[SettingsRepository.KONOMI_IP]
            ?.takeUnless { it == ConnectionSourcePolicy.KONOMI_PLACEHOLDER }
            .orEmpty()
        val konomiPort = prefs[SettingsRepository.KONOMI_PORT]?.ifBlank { "7000" } ?: "7000"
        return SettingsRepository.LegacyProfileMigrationSeed(
            konomiIp = konomiIp,
            konomiPort = konomiPort,
            jellyfin = prefs.toJellyfinSettingsSnapshot(),
            honomiSessionExpired = prefs[SettingsRepository.HONOMI_SESSION_EXPIRED] ?: false,
            jellyfinSessionExpired = prefs[SettingsRepository.JELLYFIN_SESSION_EXPIRED] ?: false,
            uiPreferences = prefs.toProfileUiPreferences(),
            hasConfiguredSettings = prefs.hasConfiguredSettings(),
            isPendingAccountRecovery = prefs[PENDING_ACCOUNT_RECOVERY] == true,
        )
    }
}
