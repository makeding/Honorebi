package com.beeregg2001.komorebi.data

import com.beeregg2001.komorebi.R
import android.content.Context
import android.content.res.Resources
import android.util.Log
import java.util.Locale
import com.beeregg2001.komorebi.common.UrlBuilder
import com.beeregg2001.komorebi.util.SharedGson
import com.google.gson.reflect.TypeToken
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import com.beeregg2001.komorebi.data.model.NHKExclusionMode
import com.beeregg2001.komorebi.data.model.NHKExclusionState
import androidx.datastore.preferences.preferencesDataStore
import androidx.datastore.preferences.core.Preferences
import com.beeregg2001.komorebi.data.account.AccountRecoverySummary
import com.beeregg2001.komorebi.data.account.KomorebiAccount
import com.beeregg2001.komorebi.data.profile.DEFAULT_OWNER_PROFILE_ID
import com.beeregg2001.komorebi.data.profile.ProfileRegistry
import com.beeregg2001.komorebi.data.profile.ProfileUiPreferences
import com.beeregg2001.komorebi.data.profile.UserProfile
import com.beeregg2001.komorebi.data.repository.settings.AccountRecoveryStore
import com.beeregg2001.komorebi.data.repository.settings.AccountSettingsMigration
import com.beeregg2001.komorebi.data.repository.settings.CloudflareProfileMigration
import com.beeregg2001.komorebi.data.repository.settings.ConnectionSettingsStore
import com.beeregg2001.komorebi.data.repository.settings.PENDING_ACCOUNT_RECOVERY
import com.beeregg2001.komorebi.data.repository.settings.ProfileProjectionStore
import com.beeregg2001.komorebi.data.repository.settings.accountKeys
import com.beeregg2001.komorebi.data.repository.settings.syncAccount
import com.beeregg2001.komorebi.data.repository.settings.toProfileUiPreferences
import com.beeregg2001.komorebi.data.repository.settings.uiPreferenceBooleanKeys
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import com.beeregg2001.komorebi.data.model.CmSkipMode
import com.beeregg2001.komorebi.data.api.interceptor.CloudflareAccessConfiguration
import com.beeregg2001.komorebi.data.network.HeaderProfileSettings
import com.beeregg2001.komorebi.data.network.HeaderProfile
import com.beeregg2001.komorebi.data.network.HeaderOverride
import com.beeregg2001.komorebi.data.network.HeaderProfileBackends
import com.beeregg2001.komorebi.data.api.jellyfin.isReady
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import javax.inject.Inject
import javax.inject.Singleton

internal fun Preferences.isPrimaryBackendConfigured(): Boolean {
    val backend = resolvedBackendType()
    return when (backend) {
        "TIF" -> true
        else -> configuredConnectionSources().any { it.backend == backend }
    }
}

private val Context.dataStore by preferencesDataStore(name = "settings", produceMigrations = { listOf(AccountSettingsMigration(it), CloudflareProfileMigration(it)) })
private val LEGACY_FAVORITE_BASEBALL_TEAMS = stringPreferencesKey("favorite_baseball_teams")
private val RECORD_CACHE_OWNER = stringPreferencesKey("record_cache_owner")
private const val LEGACY_BASEBALL_STARTUP_TAB = "プロ野球"
private const val DEFAULT_STARTUP_TAB = "ホーム"
private val STRING_MAP_TYPE = object : TypeToken<Map<String, String>>() {}.type

internal fun parseSeenOngoingSignaturesJson(rawJson: String?): Map<String, String> {
    if (rawJson.isNullOrBlank()) return emptyMap()
    return runCatching {
        SharedGson.instance.fromJson<Map<String, String?>>(rawJson, STRING_MAP_TYPE)
            ?.mapNotNull { (key, value) ->
                if (key.isNullOrBlank() || value == null) null else key to value
            }
            ?.toMap()
            ?: emptyMap()
    }.getOrDefault(emptyMap())
}

internal fun normalizeStartupTab(value: String?): String =
    if (value == LEGACY_BASEBALL_STARTUP_TAB) DEFAULT_STARTUP_TAB else value ?: DEFAULT_STARTUP_TAB

internal fun normalizeCmSkipMode(value: String?): String = CmSkipMode.fromPreference(value).name

internal fun ConnectionHeaderProfiles.resolve(previous: HeaderProfileSettings, context: Context): HeaderProfileSettings {
    require(profiles.map { it.id }.toSet().size == profiles.size) { androidx.core.content.ContextCompat.getContextForLanguage(context).getString(R.string.settings_header_profile_duplicate) }
    val resolved = profiles.map { profile ->
        require(profile.id.isNotBlank() && profile.name.isNotBlank()) { androidx.core.content.ContextCompat.getContextForLanguage(context).getString(R.string.settings_header_profile_name_required) }
        val old = previous.profiles.firstOrNull { it.id == profile.id }
        require(profile.headers.map { it.name.lowercase() }.toSet().size == profile.headers.size) {
            androidx.core.content.ContextCompat.getContextForLanguage(context).getString(R.string.settings_header_duplicate_name)
        }
        HeaderProfile(profile.id, profile.name.trim(), profile.headers.map { header ->
            val value = header.value ?: old?.headers?.firstOrNull { it.name.equals(header.name, true) }?.value
                ?: throw IllegalArgumentException(androidx.core.content.ContextCompat.getContextForLanguage(context).getString(R.string.settings_header_value_required))
            okhttp3.Headers.Builder().add(header.name, value)
            HeaderOverride(header.name, value)
        }, migratedCloudflareScope = old?.migratedCloudflareScope == true)
    }
    require(assignments.keys.all { it in HeaderProfileBackends.all } &&
        assignments.values.all { id -> resolved.any { it.id == id } }) { androidx.core.content.ContextCompat.getContextForLanguage(context).getString(R.string.settings_header_profile_invalid_assignment) }
    return HeaderProfileSettings(resolved, assignments)
}

@EntryPoint
@InstallIn(SingletonComponent::class)
interface SettingsRepositoryEntryPoint {
    fun settingsRepository(): SettingsRepository
}

internal fun resolveSettingsRepository(context: Context): SettingsRepository {
    val appContext = context.applicationContext ?: context
    return if (appContext is dagger.hilt.internal.GeneratedComponentManagerHolder) {
        dagger.hilt.android.EntryPointAccessors.fromApplication(
            appContext,
            SettingsRepositoryEntryPoint::class.java
        ).settingsRepository()
    } else {
        SettingsRepository(appContext)
    }
}

@Singleton
enum class JellyfinAudioAutoKaraokeMode(val prefValue: String) {
    OFF("OFF"),
    AFTER_5S("AFTER_5S"),
    IMMEDIATE("IMMEDIATE");

    companion object {
        fun fromPreference(raw: String?): JellyfinAudioAutoKaraokeMode =
            entries.firstOrNull { it.prefValue == raw } ?: OFF
    }
}

class SettingsRepository @Inject constructor(
    @ApplicationContext context: Context
) {
    sealed interface SettingsMutation {
        data class HonomiSessionExpired(val expired: Boolean) : SettingsMutation
        data class JellyfinChanged(
            val snapshot: JellyfinSettingsSnapshot,
            val expired: Boolean,
            val urlExplicitlyChanged: Boolean = false,
        ) : SettingsMutation
        data class UiPreferencesChanged(val prefs: ProfileUiPreferences) : SettingsMutation
        data class SharedKonomiChanged(val ip: String, val port: String) : SettingsMutation
        data class ConnectionSettingsSaved(
            val konomiIp: String,
            val konomiPort: String,
            val jellyfin: JellyfinSettingsSnapshot,
        ) : SettingsMutation
    }

    data class LegacyProfileMigrationSeed(
        val konomiIp: String,
        val konomiPort: String,
        val jellyfin: JellyfinSettingsSnapshot,
        val honomiSessionExpired: Boolean,
        val jellyfinSessionExpired: Boolean,
        val uiPreferences: ProfileUiPreferences,
        val hasConfiguredSettings: Boolean,
        val isPendingAccountRecovery: Boolean,
    )

    private val context: Context = context.applicationContext ?: context
    private val settingsScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val networkSettingsMutex = Mutex()
    private val _settingsMutations = MutableSharedFlow<SettingsMutation>(extraBufferCapacity = 32)
    val settingsMutations: SharedFlow<SettingsMutation> = _settingsMutations.asSharedFlow()

    private val _cloudflareAccessConfiguration = MutableStateFlow(CloudflareAccessConfiguration())
    private val cloudflareAccessReady = CompletableDeferred<CloudflareAccessConfiguration>()
    val cloudflareAccessConfiguration: StateFlow<CloudflareAccessConfiguration> =
        _cloudflareAccessConfiguration.asStateFlow()

    /**
     * Returns the latest access configuration, waiting for initial DataStore load if needed.
     * Call only from background / OkHttp / ExoPlayer loader threads, never the main thread.
     */
    fun awaitCloudflareAccessConfigurationBlocking(): CloudflareAccessConfiguration {
        if (!cloudflareAccessReady.isCompleted) {
            kotlinx.coroutines.runBlocking { cloudflareAccessReady.await() }
        }
        return _cloudflareAccessConfiguration.value
    }

    private suspend fun awaitNetworkConfig(expected: CloudflareAccessConfiguration) {
        cloudflareAccessConfiguration.first { it == expected }
    }

    internal val connectionStore = ConnectionSettingsStore(
        context = context,
        dataStore = context.dataStore,
        mutex = networkSettingsMutex,
        awaitNetworkConfig = ::awaitNetworkConfig,
        emitMutation = { _settingsMutations.tryEmit(it) },
    )

    internal val profileProjectionStore = ProfileProjectionStore(
        dataStore = context.dataStore,
        mutex = networkSettingsMutex,
        buildNetworkConfig = connectionStore::buildNetworkConfiguration,
        awaitNetworkConfig = ::awaitNetworkConfig,
    )

    internal val accountRecoveryStore = AccountRecoveryStore(
        context = context,
        dataStore = context.dataStore,
        mutex = networkSettingsMutex,
        buildNetworkConfig = connectionStore::buildNetworkConfiguration,
        awaitNetworkConfig = ::awaitNetworkConfig,
    )

    private fun Preferences.networkConfiguration(): CloudflareAccessConfiguration =
        connectionStore.buildNetworkConfiguration(this)

    suspend fun awaitCloudflareAccessConfiguration(): CloudflareAccessConfiguration =
        cloudflareAccessReady.await()

    init {
        settingsScope.launch(Dispatchers.IO) {
            try {
                this@SettingsRepository.context.dataStore.data.collect { prefs ->
                    val config = connectionStore.buildNetworkConfiguration(prefs)
                    _cloudflareAccessConfiguration.value = config
                    com.beeregg2001.komorebi.data.network.LocalNetworkTls.setEnabled(
                        prefs[TRUST_LOCAL_SELF_SIGNED_CERTS] ?: false
                    )
                    if (!cloudflareAccessReady.isCompleted) {
                        cloudflareAccessReady.complete(config)
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
                if (!cloudflareAccessReady.isCompleted) {
                    cloudflareAccessReady.complete(_cloudflareAccessConfiguration.value)
                }
            }
        }
    }
    companion object {
        val BACKEND_TYPE = stringPreferencesKey("backend_type")
        val EDCB_IP = stringPreferencesKey("edcb_ip")
        val EDCB_PORT = stringPreferencesKey("edcb_port")
        val EDCB_HTTP_PORT = stringPreferencesKey("edcb_http_port")

        val EDCB_RECORD_PLAY_METHOD = stringPreferencesKey("edcb_record_play_method")
        val EPGSTATION_IP = stringPreferencesKey("epgstation_ip")
        val EPGSTATION_PORT = stringPreferencesKey("epgstation_port")

        val KONOMI_IP = stringPreferencesKey("konomi_ip")
        val KONOMI_PORT = stringPreferencesKey("konomi_port")
        val MIRAKURUN_IP = stringPreferencesKey("mirakurun_ip")
        val MIRAKURUN_PORT = stringPreferencesKey("mirakurun_port")
        val PREFERRED_STREAM_SOURCE = stringPreferencesKey("preferred_stream_source")
        val COMMENT_SPEED = stringPreferencesKey("comment_speed")
        val COMMENT_FONT_SIZE = stringPreferencesKey("comment_font_size")
        val COMMENT_OPACITY = stringPreferencesKey("comment_opacity")
        val COMMENT_MAX_LINES = stringPreferencesKey("comment_max_lines")
        val COMMENT_DEFAULT_DISPLAY = stringPreferencesKey("comment_default_display")
        val COMMENT_ENGINE = stringPreferencesKey("comment_engine")
        val COMMENT_WORD_COUNTER = stringPreferencesKey("comment_word_counter")
        val LIVE_QUALITY = stringPreferencesKey("live_quality")
        val VIDEO_QUALITY = stringPreferencesKey("video_quality")
        val LIVE_QUALITY_CELLULAR = stringPreferencesKey("live_quality_cellular")
        val VIDEO_QUALITY_CELLULAR = stringPreferencesKey("video_quality_cellular")
        val LIVE_SUBTITLE_DEFAULT = stringPreferencesKey("live_subtitle_default")
        val VIDEO_SUBTITLE_DEFAULT = stringPreferencesKey("video_subtitle_default")
        val SUBTITLE_FONT = stringPreferencesKey("subtitle_font")
        val SUBTITLE_COMMENT_LAYER = stringPreferencesKey("subtitle_comment_layer")
        val AUDIO_OUTPUT_MODE = stringPreferencesKey("audio_output_mode")
        val HDR_RENDER_MODE = stringPreferencesKey("hdr_render_mode")
        val VIDEO_PLAYBACK_SPEED = stringPreferencesKey("video_playback_speed")
        val SMB_SUBTITLE_ENABLED = stringPreferencesKey("smb_subtitle_enabled")
        val SMB_SUBTITLE_STYLE = stringPreferencesKey("smb_subtitle_style")
        val SMB_SUBTITLE_SIZE = stringPreferencesKey("smb_subtitle_size")
        val SMB_TITLE_MODE = stringPreferencesKey("smb_title_mode")

        val PLAYER_UI_MODE = stringPreferencesKey("player_ui_mode")
        val AUTO_CM_SKIP = stringPreferencesKey("auto_cm_skip")
        val RECORDED_SEEK_STEP_SECONDS = stringPreferencesKey("recorded_seek_step_seconds")
        val PREFER_ORIGINAL_MPEG_TS = stringPreferencesKey("prefer_original_mpeg_ts")

        val LAB_ALLOW_MIRAKURUN_DUAL = stringPreferencesKey("lab_allow_mirakurun_dual")
        val POST_RECORDING_BATCH_LIST = stringPreferencesKey("post_recording_batch_list")
        val GEMINI_API_KEY = stringPreferencesKey("gemini_api_key")
        val ENABLE_AI_NORMALIZATION = stringPreferencesKey("enable_ai_normalization")

        val HOME_PICKUP_GENRE = stringPreferencesKey("home_pickup_genre")
        val EXCLUDE_PAID_BROADCASTS = stringPreferencesKey("exclude_paid_broadcasts")
        val LATE_NIGHT_WATCH_MODE = stringPreferencesKey("late_night_watch_mode")
        val SPOILER_BLUR_ENABLED = stringPreferencesKey("spoiler_blur_enabled")
        val JIKKYO_FESTIVAL_ALERT = stringPreferencesKey("jikkyo_festival_alert")
        val CM_PANIC_ZAP_ENABLED = stringPreferencesKey("cm_panic_zap_enabled")
        val RANDOM_GACHA_ENABLED = stringPreferencesKey("random_gacha_enabled")
        val NHK_EXCLUSION_MODE = stringPreferencesKey("nhk_exclusion_mode")
        val NHK_EXCLUSION_EXPIRES_AT = longPreferencesKey("nhk_exclusion_expires_at")
        val HOME_PICKUP_TIME = stringPreferencesKey("home_pickup_time")
        val STARTUP_TAB = stringPreferencesKey("startup_tab")
        val STARTUP_FOCUS_TARGET = stringPreferencesKey("startup_focus_target")
        val STARTUP_CHANNEL = stringPreferencesKey("startup_channel")
        val PLAYER_CLOCK_MODE = stringPreferencesKey("player_clock_mode")
        val SHOW_LIVE_PROGRAM_TRANSITION_TITLE = booleanPreferencesKey("show_live_program_transition_title")
        val HOME_SHOW_HISTORY = booleanPreferencesKey("home_show_history")
        val HOME_SHOW_RECENT_RECORDINGS = booleanPreferencesKey("home_show_recent_recordings")
        val HOME_SHOW_JELLYFIN_VIDEOS = booleanPreferencesKey("home_show_jellyfin_videos")
        val HOME_SHOW_JELLYFIN_AUDIO = booleanPreferencesKey("home_show_jellyfin_audio")
        val HOME_SHOW_LAST_WATCHED = booleanPreferencesKey("home_show_last_watched")
        val HOME_SHOW_HOT_CHANNELS = booleanPreferencesKey("home_show_hot_channels")
        val HOME_SHOW_PICKUP = booleanPreferencesKey("home_show_pickup")
        val HOME_SHOW_UPCOMING_RESERVES = booleanPreferencesKey("home_show_upcoming_reserves")
        val TIME_FORMAT = stringPreferencesKey("time_format")
        val APP_THEME = stringPreferencesKey("app_theme")
        val DEFAULT_RECORD_LIST_VIEW = stringPreferencesKey("default_record_list_view")
        val LAUNCHER_APP_ORDER = stringPreferencesKey("launcher_app_order")
        val LAUNCHER_APP_HIDDEN = stringPreferencesKey("launcher_app_hidden")
        val HOME_QUICK_SHORTCUTS = stringPreferencesKey("home_quick_shortcuts")
        val HIDE_LAUNCHER_APP_LABELS = booleanPreferencesKey("hide_launcher_app_labels")
        val HIDE_APPS_TAB = booleanPreferencesKey("hide_apps_tab")
        val LAUNCHER_APP_COLUMNS = stringPreferencesKey("launcher_app_columns")
        val UI_SOUND_EFFECTS_MODE = stringPreferencesKey("ui_sound_effects_mode")
        val FOCUS_SCROLL_MODE = stringPreferencesKey("focus_scroll_mode")
        val TAB_BOUNDARY_HINT_SEEN_COUNT = intPreferencesKey("tab_boundary_hint_seen_count")

        val RECEIVE_BETA_UPDATES = booleanPreferencesKey("receive_beta_updates")
        val TRUST_LOCAL_SELF_SIGNED_CERTS = booleanPreferencesKey("trust_local_self_signed_certs")
        val HIDE_SUB_CHANNELS = booleanPreferencesKey("hide_sub_channels")
        val SHOW_BANGUMI_CHINESE_INFO = booleanPreferencesKey("show_bangumi_chinese_info")

        fun defaultShowBangumiChineseInfo(
            systemLocale: Locale? = resolveSystemLocale(),
        ): Boolean {
            val language = systemLocale?.language?.lowercase(Locale.ROOT) ?: return false
            return language == "zh"
        }

        private fun resolveSystemLocale(): Locale? {
            val systemConfig = Resources.getSystem()?.configuration
            val systemLocales = systemConfig?.locales
            return if (systemLocales != null && !systemLocales.isEmpty) {
                systemLocales[0]
            } else {
                Locale.getDefault()
            }
        }
        val TIF_INTEGRATION_ENABLED = booleanPreferencesKey("tif_integration_enabled")
        val TIF_HIDE_EMPTY_INPUTS = booleanPreferencesKey("tif_hide_empty_inputs")
        val CAST_ACCESS_MODE = stringPreferencesKey("cast_access_mode")
        val REMOTE_VOLUME_CONTROL_MODE = stringPreferencesKey("remote_volume_control_mode")
        val JELLYFIN_AUDIO_AUTO_KARAOKE_MODE = stringPreferencesKey("jellyfin_audio_auto_karaoke_mode")
        val TIF_SHOW_TUNER_INPUTS = booleanPreferencesKey("tif_show_tuner_inputs")
        val TIF_NO_SIGNAL_STYLE = stringPreferencesKey("tif_no_signal_style")
        val TIF_NO_SIGNAL_ACCENT_COLOR = stringPreferencesKey("tif_no_signal_accent_color")

        val WATCH_NEXT_ENABLED = booleanPreferencesKey("watch_next_enabled")
        val WATCH_NEXT_NEXT_EPISODE_ENABLED = booleanPreferencesKey("watch_next_next_episode_enabled")
        val PREVIEW_CHANNEL_LIVE_ENABLED = booleanPreferencesKey("preview_channel_live_enabled")
        val PREVIEW_CHANNEL_RECORDINGS_ENABLED = booleanPreferencesKey("preview_channel_recordings_enabled")
        val REMOTE_SHORTCUT_KEYS_ENABLED = booleanPreferencesKey("remote_shortcut_keys_enabled")
        val REMOTE_NUMBER_TUNING_ENABLED = booleanPreferencesKey("remote_number_tuning_enabled")
        val OS_PIP_AUTO_ENTER_ENABLED = booleanPreferencesKey("os_pip_auto_enter_enabled")
        val BACKGROUND_PLAYBACK_MODE = stringPreferencesKey("background_playback_mode")

        val SCREENSAVER_ENABLED = booleanPreferencesKey("screensaver_enabled")
        val SCREENSAVER_TIMEOUT_MINUTES = intPreferencesKey("screensaver_timeout_minutes")
        val SCREENSAVER_PLAYER_TIMEOUT_MINUTES = intPreferencesKey("screensaver_player_timeout_minutes")
        val SCREENSAVER_PLAYER_STYLE = stringPreferencesKey("screensaver_player_style")
        val PLAYER_END_SLEEP_MINUTES = intPreferencesKey("player_end_sleep_minutes")
        val SCREENSAVER_SLEEP_MINUTES = intPreferencesKey("screensaver_sleep_minutes")
        val NO_SIGNAL_ALLOW_SLEEP = booleanPreferencesKey("no_signal_allow_sleep")
        val SCREENSAVER_INTERVAL_SECONDS = intPreferencesKey("screensaver_interval_seconds")
        val SCREENSAVER_TRANSITION = stringPreferencesKey("screensaver_transition")
        val SCREENSAVER_IMAGE_URIS = stringPreferencesKey("screensaver_image_uris")
        val SCREENSAVER_SHOW_UPCOMING = booleanPreferencesKey("screensaver_show_upcoming")

        val AVAILABLE_STREAM_QUALITIES = stringPreferencesKey("available_stream_qualities")

        // ★ 変更: 個別のSMBキーを廃止し、JSONリスト用のキーを新設
        val SMB_SERVER_LIST = stringPreferencesKey("smb_server_list")

        // ★ 追加: 番組表の設定キー
        val EPG_COLUMN_COUNT = stringPreferencesKey("epg_column_count")
        val EPG_FONT_SIZE_SCALE = stringPreferencesKey("epg_font_size_scale")
        val EPG_VISIBLE_HOURS = stringPreferencesKey("epg_visible_hours")
        val CF_ACCESS_CLIENT_ID = stringPreferencesKey("cf_access_client_id")
        val CF_ACCESS_CLIENT_SECRET = stringPreferencesKey("cf_access_client_secret")
        val LAST_SEEN_VERSION_CODE = intPreferencesKey("last_seen_version_code")

        // データ放送設定
        val DATA_BROADCASTING_ALLOW_EXTERNAL_NETWORK =
            booleanPreferencesKey("data_broadcasting_allow_external_network")
        val DATA_BROADCASTING_ZIPCODE = stringPreferencesKey("data_broadcasting_zipcode")
        val DATA_BROADCASTING_PREFECTURE_CODE =
            stringPreferencesKey("data_broadcasting_prefecture_code")
        val DATA_BROADCASTING_VIRTUAL_REMOTE_MODE =
            stringPreferencesKey("data_broadcasting_virtual_remote_mode")
        val DATA_BROADCASTING_PRELOAD_B24 =
            booleanPreferencesKey("data_broadcasting_preload_b24")

        // デバッグ設定
        val DEBUG_MENU_ENABLED = booleanPreferencesKey("debug_menu_enabled")
        val PLAYER_DRM_ENABLED = booleanPreferencesKey("player_drm_enabled")

        // 通知センター
        val NOTIFICATION_ONGOING_COLLAPSED = booleanPreferencesKey("notification_ongoing_collapsed")
        val NOTIFICATION_SEEN_ONGOING_SIGNATURES =
            stringPreferencesKey("notification_seen_ongoing_signatures")

        // Jellyfin (独立した追加ソース)
        val JELLYFIN_ENABLED = booleanPreferencesKey("jellyfin_enabled")
        val JELLYFIN_URL = stringPreferencesKey("jellyfin_url")
        val JELLYFIN_USERNAME = stringPreferencesKey("jellyfin_username")
        val JELLYFIN_USER_ID = stringPreferencesKey("jellyfin_user_id")
        val JELLYFIN_ACCESS_TOKEN = stringPreferencesKey("jellyfin_access_token")
        val JELLYFIN_DEVICE_ID = stringPreferencesKey("jellyfin_device_id")
        val JELLYFIN_SESSION_EXPIRED = booleanPreferencesKey("jellyfin_session_expired")
        val HONOMI_SESSION_EXPIRED = booleanPreferencesKey("honomi_session_expired")

        // Multi-profile projection & header routing keys
        val ACTIVE_PROFILE_ID = stringPreferencesKey("active_profile_id")
        val ACTIVE_PROFILE_IS_OWNER = booleanPreferencesKey("active_profile_is_owner")
        val HONOMI_USE_SHARED_SERVER = booleanPreferencesKey("honomi_use_shared_server")
        val HONOMI_CUSTOM_HEADER_PROFILE_ID = stringPreferencesKey("honomi_custom_header_profile_id")
        val JELLYFIN_USE_SHARED_SERVER = booleanPreferencesKey("jellyfin_use_shared_server")
        val JELLYFIN_CUSTOM_HEADER_PROFILE_ID = stringPreferencesKey("jellyfin_custom_header_profile_id")
    }

    internal val mobileCapabilities = context.dataStore.data.map { prefs ->
        moe.huggy.honorebi.data.BackendCapabilities(
            backend = prefs.resolvedBackendType(),
            primary = prefs.isPrimaryBackendConfigured(),
            jellyfin = prefs.toJellyfinSettingsSnapshot().isReady,
            smb = prefs.visibleSmbServers().isNotEmpty(),
            honomi = ConnectionSource.KONOMITV in prefs.configuredConnectionSources(),
        )
    }

    val isInitialized: Flow<Boolean> = context.dataStore.data
        .map { preferences ->
            preferences.isPrimaryBackendConfigured() || preferences.toJellyfinSettingsSnapshot().isReady
        }

    suspend fun isPrimaryBackendConfigured(): Boolean =
        context.dataStore.data.first().isPrimaryBackendConfigured()

    val isPendingAccountRecovery: Flow<Boolean> = context.dataStore.data
        .map { it[PENDING_ACCOUNT_RECOVERY] == true }

    fun readRecoverableAccountSummary(): AccountRecoverySummary =
        accountRecoveryStore.readRecoverableAccountSummary()

    suspend fun restoreFromSystemAccount() =
        accountRecoveryStore.restoreFromSystemAccount()

    @androidx.annotation.VisibleForTesting
    internal suspend fun clearForTesting() =
        accountRecoveryStore.clearForTesting()

    suspend fun discardSystemAccountAndStartFresh() =
        accountRecoveryStore.discardSystemAccountAndStartFresh()

    val backendType: Flow<String> = context.dataStore.data.map { it.resolvedBackendType() }
    internal data class HomeSource(val profileId: String, val backend: String, val ip: String?, val port: String?)

    // Read the profile and its projected endpoint from the same DataStore revision.
    internal val homeSource = context.dataStore.data.map {
        val backend = it.resolvedBackendType()
        if (backend == "EPGSTATION") {
            HomeSource(it.activeProfileId(), backend, it[EPGSTATION_IP], it[EPGSTATION_PORT])
        } else {
            HomeSource(it.activeProfileId(), backend, it[KONOMI_IP], it[KONOMI_PORT])
        }
    }.distinctUntilChanged()
    val lastSeenVersionCode: Flow<Int?> = context.dataStore.data.map { it[LAST_SEEN_VERSION_CODE] }
    suspend fun updateLastSeenVersionCode(versionCode: Int) {
        context.dataStore.edit { it[LAST_SEEN_VERSION_CODE] = versionCode }
    }
    val recordCacheOwner: Flow<String?> = context.dataStore.data.map { it[RECORD_CACHE_OWNER] }
    val recordCacheEligible: Flow<Boolean> = context.dataStore.data.map {
        val current = it.connectionSettingsSnapshot().recordCacheIdentity()
        current != null && (it[RECORD_CACHE_OWNER] == null || it[RECORD_CACHE_OWNER] == current)
    }
    suspend fun setRecordCacheOwner(owner: String) {
        context.dataStore.edit { it[RECORD_CACHE_OWNER] = owner }
    }
    val edcbIp: Flow<String> = context.dataStore.data.map { it[EDCB_IP] ?: "" }
    val edcbPort: Flow<String> = context.dataStore.data.map { it[EDCB_PORT] ?: "4510" }
    val edcbHttpPort: Flow<String> = context.dataStore.data.map { it[EDCB_HTTP_PORT] ?: "5510" }
    val edcbRecordPlayMethod: Flow<String> =
        context.dataStore.data.map { it[EDCB_RECORD_PLAY_METHOD] ?: "DIRECT" }
    val epgStationIp: Flow<String> = context.dataStore.data.map { it[EPGSTATION_IP] ?: "" }
    val epgStationPort: Flow<String> = context.dataStore.data.map { it[EPGSTATION_PORT] ?: "8888" }
    val konomiIp: Flow<String> =
        context.dataStore.data.map { it[KONOMI_IP] ?: "https://192-168-xxx-xxx.local.konomi.tv" }
    val konomiPort: Flow<String> = context.dataStore.data.map { it[KONOMI_PORT] ?: "7000" }
    val mirakurunIp: Flow<String> = context.dataStore.data.map { it[MIRAKURUN_IP] ?: "" }
    val mirakurunPort: Flow<String> = context.dataStore.data.map { it[MIRAKURUN_PORT] ?: "40772" }
    val preferredStreamSource: Flow<String> =
        context.dataStore.data.map { it[PREFERRED_STREAM_SOURCE] ?: "KONOMITV" }
    val commentSpeed: Flow<String> = context.dataStore.data.map { it[COMMENT_SPEED] ?: "1.0" }
    val commentFontSize: Flow<String> =
        context.dataStore.data.map { it[COMMENT_FONT_SIZE] ?: "1.0" }
    val commentOpacity: Flow<String> = context.dataStore.data.map { it[COMMENT_OPACITY] ?: "1.0" }
    val commentMaxLines: Flow<String> = context.dataStore.data.map { it[COMMENT_MAX_LINES] ?: "0" }
    val commentDefaultDisplay: Flow<String> =
        context.dataStore.data.map { it[COMMENT_DEFAULT_DISPLAY] ?: "ON" }
    val commentEngine: Flow<String> =
        context.dataStore.data.map { it[COMMENT_ENGINE] ?: "DFM_HARDWARE" }
    val commentWordCounter: Flow<String> =
        context.dataStore.data.map { it[COMMENT_WORD_COUNTER] ?: "ON" }
    val liveQuality: Flow<String> = context.dataStore.data.map { it[LIVE_QUALITY] ?: "1080p-60fps" }
    val videoQuality: Flow<String> =
        context.dataStore.data.map { it[VIDEO_QUALITY] ?: "1080p-60fps" }
    val liveQualityCellular: Flow<String> =
        context.dataStore.data.map { it[LIVE_QUALITY_CELLULAR] ?: "540p" }
    val videoQualityCellular: Flow<String> =
        context.dataStore.data.map { it[VIDEO_QUALITY_CELLULAR] ?: "540p" }
    val liveSubtitleDefault: Flow<String> =
        context.dataStore.data.map { it[LIVE_SUBTITLE_DEFAULT] ?: "ON" }
    val videoSubtitleDefault: Flow<String> =
        context.dataStore.data.map { it[VIDEO_SUBTITLE_DEFAULT] ?: "ON" }
    val subtitleFont: Flow<String> =
        context.dataStore.data.map { it[SUBTITLE_FONT] ?: "default" }
    val subtitleCommentLayer: Flow<String> =
        context.dataStore.data.map { it[SUBTITLE_COMMENT_LAYER] ?: "CommentOnTop" }
    val audioOutputMode: Flow<String> =
        context.dataStore.data.map { it[AUDIO_OUTPUT_MODE] ?: "DOWNMIX" }
    val hdrRenderMode: Flow<String> =
        context.dataStore.data.map { it[HDR_RENDER_MODE] ?: "ORIGINAL" }
    val videoPlaybackSpeed: Flow<String> =
        context.dataStore.data.map { it[VIDEO_PLAYBACK_SPEED] ?: "1.0" }
    val smbSubtitleEnabled: Flow<String> =
        context.dataStore.data.map { it[SMB_SUBTITLE_ENABLED] ?: "OFF" }
    val smbSubtitleStyle: Flow<String> =
        context.dataStore.data.map { it[SMB_SUBTITLE_STYLE] ?: "OUTLINE" }
    val smbSubtitleSize: Flow<String> =
        context.dataStore.data.map { it[SMB_SUBTITLE_SIZE] ?: "MEDIUM" }
    val smbTitleMode: Flow<String> =
        context.dataStore.data.map { it[SMB_TITLE_MODE] ?: "FRIENDLY" }
    val playerUiMode: Flow<String> = context.dataStore.data.map { it[PLAYER_UI_MODE] ?: "CLASSIC" }
    val autoCmSkip: Flow<String> = context.dataStore.data.map { normalizeCmSkipMode(it[AUTO_CM_SKIP]) }
    val recordedSeekStepSeconds: Flow<Int> = context.dataStore.data.map {
        when (it[RECORDED_SEEK_STEP_SECONDS]) {
            "5" -> 5
            "10" -> 10
            "15" -> 15
            else -> 30
        }
    }
    val preferOriginalMpegTs: Flow<String> =
        context.dataStore.data.map { it[PREFER_ORIGINAL_MPEG_TS] ?: "OFF" }
    val labAllowMirakurunDual: Flow<String> =
        context.dataStore.data.map { it[LAB_ALLOW_MIRAKURUN_DUAL] ?: "OFF" }
    val postRecordingBatchList: Flow<String> =
        context.dataStore.data.map { it[POST_RECORDING_BATCH_LIST] ?: "[]" }
    val geminiApiKey: Flow<String> = context.dataStore.data.map { it[GEMINI_API_KEY] ?: "" }
    val enableAiNormalization: Flow<String> =
        context.dataStore.data.map { it[ENABLE_AI_NORMALIZATION] ?: "OFF" }
    val homePickupGenre: Flow<String> =
        context.dataStore.data.map { it[HOME_PICKUP_GENRE] ?: "アニメ" }
    val excludePaidBroadcasts: Flow<String> =
        context.dataStore.data.map { it[EXCLUDE_PAID_BROADCASTS] ?: "OFF" }
    val lateNightWatchMode: Flow<String> =
        context.dataStore.data.map { it[LATE_NIGHT_WATCH_MODE] ?: "OFF" }
    val spoilerBlurEnabled: Flow<String> =
        context.dataStore.data.map { it[SPOILER_BLUR_ENABLED] ?: "OFF" }
    val jikkyoFestivalAlert: Flow<String> =
        context.dataStore.data.map { it[JIKKYO_FESTIVAL_ALERT] ?: "OFF" }
    val cmPanicZapEnabled: Flow<String> =
        context.dataStore.data.map { it[CM_PANIC_ZAP_ENABLED] ?: "OFF" }
    val randomGachaEnabled: Flow<String> =
        context.dataStore.data.map { it[RANDOM_GACHA_ENABLED] ?: "ON" }
    val nhkExclusionPreferences: Flow<NHKExclusionState> = context.dataStore.data.map {
        NHKExclusionState(
            mode = NHKExclusionMode.fromPreference(it[NHK_EXCLUSION_MODE]),
            expiresAtMillis = it[NHK_EXCLUSION_EXPIRES_AT],
        )
    }

    suspend fun saveNHKExclusion(state: NHKExclusionState) {
        context.dataStore.edit {
            it[NHK_EXCLUSION_MODE] = state.mode.name
            if (state.expiresAtMillis == null) it.remove(NHK_EXCLUSION_EXPIRES_AT)
            else it[NHK_EXCLUSION_EXPIRES_AT] = state.expiresAtMillis
        }
    }
    val homePickupTime: Flow<String> = context.dataStore.data.map { it[HOME_PICKUP_TIME] ?: "自動" }
    val startupTab: Flow<String> = context.dataStore.data.map {
        normalizeStartupTab(it[STARTUP_TAB])
    }
    val startupFocusTarget: Flow<StartupFocusTarget> = context.dataStore.data.map {
        StartupFocusTarget.fromPreference(it[STARTUP_FOCUS_TARGET])
    }
    val startupChannel: Flow<String> = context.dataStore.data.map { it[STARTUP_CHANNEL] ?: "OFF" }
    val playerClockMode: Flow<PlayerClockMode> = context.dataStore.data.map {
        PlayerClockMode.fromPreference(it[PLAYER_CLOCK_MODE])
    }
    val showLiveProgramTransitionTitle: Flow<Boolean> = context.dataStore.data.map {
        it[SHOW_LIVE_PROGRAM_TRANSITION_TITLE] ?: true
    }
    val homeSectionVisibility: Flow<HomeSectionVisibility> = context.dataStore.data.map { prefs ->
        HomeSectionVisibility(
            showHistory = prefs[HOME_SHOW_HISTORY] ?: HomeSection.HISTORY.defaultEnabled,
            showRecentRecordings = prefs[HOME_SHOW_RECENT_RECORDINGS] ?: HomeSection.RECENT_RECORDINGS.defaultEnabled,
            showJellyfinVideos = prefs[HOME_SHOW_JELLYFIN_VIDEOS] ?: HomeSection.JELLYFIN_VIDEOS.defaultEnabled,
            showJellyfinAudio = prefs[HOME_SHOW_JELLYFIN_AUDIO] ?: HomeSection.JELLYFIN_AUDIO.defaultEnabled,
            showLastWatched = prefs[HOME_SHOW_LAST_WATCHED] ?: HomeSection.LAST_WATCHED.defaultEnabled,
            showHotChannels = prefs[HOME_SHOW_HOT_CHANNELS] ?: HomeSection.HOT_CHANNELS.defaultEnabled,
            showPickup = prefs[HOME_SHOW_PICKUP] ?: HomeSection.PICKUP.defaultEnabled,
            showUpcomingReserves = prefs[HOME_SHOW_UPCOMING_RESERVES] ?: HomeSection.UPCOMING_RESERVES.defaultEnabled,
        )
    }

    suspend fun setHomeSectionEnabled(section: HomeSection, enabled: Boolean) {
        val key = when (section) {
            HomeSection.HISTORY -> HOME_SHOW_HISTORY
            HomeSection.RECENT_RECORDINGS -> HOME_SHOW_RECENT_RECORDINGS
            HomeSection.JELLYFIN_VIDEOS -> HOME_SHOW_JELLYFIN_VIDEOS
            HomeSection.JELLYFIN_AUDIO -> HOME_SHOW_JELLYFIN_AUDIO
            HomeSection.LAST_WATCHED -> HOME_SHOW_LAST_WATCHED
            HomeSection.HOT_CHANNELS -> HOME_SHOW_HOT_CHANNELS
            HomeSection.PICKUP -> HOME_SHOW_PICKUP
            HomeSection.UPCOMING_RESERVES -> HOME_SHOW_UPCOMING_RESERVES
        }
        saveBoolean(key, enabled)
    }
    val timeFormat: Flow<String> = context.dataStore.data.map { it[TIME_FORMAT] ?: "24H" }
    val appTheme: Flow<String> = context.dataStore.data.map { it[APP_THEME] ?: "MONOTONE" }
    val defaultRecordListView: Flow<String> =
        context.dataStore.data.map { it[DEFAULT_RECORD_LIST_VIEW] ?: "LIST" }
    val launcherAppOrder: Flow<String> =
        context.dataStore.data.map { it[LAUNCHER_APP_ORDER] ?: "[]" }
    val launcherAppHidden: Flow<String> =
        context.dataStore.data.map { it[LAUNCHER_APP_HIDDEN] ?: "[]" }
    val homeQuickShortcutsJson: Flow<String?> =
        context.dataStore.data.map { it[HOME_QUICK_SHORTCUTS] }
    val hideLauncherAppLabels: Flow<Boolean> =
        context.dataStore.data.map { it[HIDE_LAUNCHER_APP_LABELS] ?: false }
    val hideAppsTab: Flow<Boolean> =
        context.dataStore.data.map { it[HIDE_APPS_TAB] ?: false }
    val showBangumiChineseInfo: Flow<Boolean> =
        context.dataStore.data.map { it[SHOW_BANGUMI_CHINESE_INFO] ?: defaultShowBangumiChineseInfo() }
    val launcherAppColumns: Flow<String> =
        context.dataStore.data.map { it[LAUNCHER_APP_COLUMNS] ?: "AUTO" }
    val uiSoundEffectsMode: Flow<com.beeregg2001.komorebi.common.UiSoundEffectMode> =
        context.dataStore.data.map {
            com.beeregg2001.komorebi.common.UiSoundEffectMode.fromPreference(it[UI_SOUND_EFFECTS_MODE])
        }
    val focusScrollMode: Flow<com.beeregg2001.komorebi.data.FocusScrollMode> =
        context.dataStore.data.map {
            com.beeregg2001.komorebi.data.FocusScrollMode.fromPreference(it[FOCUS_SCROLL_MODE])
        }
    val tabBoundaryHintSeenCount: Flow<Int> =
        context.dataStore.data.map { it[TAB_BOUNDARY_HINT_SEEN_COUNT] ?: 0 }

    suspend fun incrementTabBoundaryHintSeenCount(maxCount: Int = 5) {
        context.dataStore.edit { prefs ->
            val current = prefs[TAB_BOUNDARY_HINT_SEEN_COUNT] ?: 0
            if (current < maxCount) {
                prefs[TAB_BOUNDARY_HINT_SEEN_COUNT] = current + 1
            }
        }
    }
    val receiveBetaUpdates: Flow<Boolean> =
        context.dataStore.data.map { it[RECEIVE_BETA_UPDATES] ?: false }
    val trustLocalSelfSignedCerts: Flow<Boolean> =
        context.dataStore.data.map { it[TRUST_LOCAL_SELF_SIGNED_CERTS] ?: false }

    suspend fun setTrustLocalSelfSignedCerts(enabled: Boolean) {
        com.beeregg2001.komorebi.data.network.LocalNetworkTls.setEnabled(enabled)
        context.dataStore.edit { it[TRUST_LOCAL_SELF_SIGNED_CERTS] = enabled }
    }
    val hideSubChannels: Flow<Boolean> =
        context.dataStore.data.map { it[HIDE_SUB_CHANNELS] ?: false }
    val tifIntegrationEnabled: Flow<Boolean> =
        context.dataStore.data.map { it[TIF_INTEGRATION_ENABLED] ?: true }
    val castAccessMode: Flow<com.beeregg2001.komorebi.data.remote.CastAccessMode> =
        context.dataStore.data.map {
            it[CAST_ACCESS_MODE]?.let(com.beeregg2001.komorebi.data.remote.CastAccessMode::valueOf)
                ?: com.beeregg2001.komorebi.data.remote.CastAccessMode.ACCOUNT
        }
    val remoteVolumeControlMode: Flow<com.beeregg2001.komorebi.data.remote.RemoteVolumeControlMode> =
        context.dataStore.data.map {
            com.beeregg2001.komorebi.data.remote.RemoteVolumeControlMode.fromPreference(
                it[REMOTE_VOLUME_CONTROL_MODE],
            )
        }
    val jellyfinAudioAutoKaraokeMode: Flow<JellyfinAudioAutoKaraokeMode> =
        context.dataStore.data.map {
            JellyfinAudioAutoKaraokeMode.fromPreference(it[JELLYFIN_AUDIO_AUTO_KARAOKE_MODE])
        }
    val tifHideEmptyInputs: Flow<Boolean> =
        context.dataStore.data.map { it[TIF_HIDE_EMPTY_INPUTS] ?: true }
    val tifShowTunerInputs: Flow<Boolean> =
        context.dataStore.data.map { it[TIF_SHOW_TUNER_INPUTS] ?: false }
    val tifNoSignalStyle: Flow<TifNoSignalStyle> =
        context.dataStore.data.map { TifNoSignalStyle.fromPreference(it[TIF_NO_SIGNAL_STYLE]) }
    val tifNoSignalAccentColor: Flow<com.beeregg2001.komorebi.data.TifNoSignalAccentColor> =
        context.dataStore.data.map {
            com.beeregg2001.komorebi.data.TifNoSignalAccentColor.fromPreference(it[TIF_NO_SIGNAL_ACCENT_COLOR])
        }

    private val defaultDeepTvFeatureSettings = DeepTvFeatureSettings()

    val deepTvFeatureSettings: Flow<DeepTvFeatureSettings> = context.dataStore.data.map { prefs ->
        val legacyOsPip = prefs[OS_PIP_AUTO_ENTER_ENABLED] ?: defaultDeepTvFeatureSettings.osPipAutoEnterEnabled
        val backgroundPlaybackMode = com.beeregg2001.komorebi.data.BackgroundPlaybackMode.fromPreference(
            value = prefs[BACKGROUND_PLAYBACK_MODE],
            legacyOsPipAutoEnter = legacyOsPip,
        )
        DeepTvFeatureSettings(
            watchNextEnabled = prefs[WATCH_NEXT_ENABLED] ?: defaultDeepTvFeatureSettings.watchNextEnabled,
            watchNextNextEpisodeEnabled = prefs[WATCH_NEXT_NEXT_EPISODE_ENABLED] ?: defaultDeepTvFeatureSettings.watchNextNextEpisodeEnabled,
            previewLiveEnabled = prefs[PREVIEW_CHANNEL_LIVE_ENABLED] ?: defaultDeepTvFeatureSettings.previewLiveEnabled,
            previewRecordingsEnabled = prefs[PREVIEW_CHANNEL_RECORDINGS_ENABLED] ?: defaultDeepTvFeatureSettings.previewRecordingsEnabled,
            remoteShortcutKeysEnabled = prefs[REMOTE_SHORTCUT_KEYS_ENABLED] ?: defaultDeepTvFeatureSettings.remoteShortcutKeysEnabled,
            remoteNumberTuningEnabled = prefs[REMOTE_NUMBER_TUNING_ENABLED] ?: defaultDeepTvFeatureSettings.remoteNumberTuningEnabled,
            osPipAutoEnterEnabled = backgroundPlaybackMode == com.beeregg2001.komorebi.data.BackgroundPlaybackMode.PIP,
            backgroundPlaybackMode = backgroundPlaybackMode,
        )
    }

    private fun keyFor(feature: DeepTvFeature): Preferences.Key<Boolean> = when (feature) {
        DeepTvFeature.WATCH_NEXT -> WATCH_NEXT_ENABLED
        DeepTvFeature.WATCH_NEXT_NEXT_EPISODE -> WATCH_NEXT_NEXT_EPISODE_ENABLED
        DeepTvFeature.PREVIEW_LIVE -> PREVIEW_CHANNEL_LIVE_ENABLED
        DeepTvFeature.PREVIEW_RECORDINGS -> PREVIEW_CHANNEL_RECORDINGS_ENABLED
        DeepTvFeature.REMOTE_SHORTCUT_KEYS -> REMOTE_SHORTCUT_KEYS_ENABLED
        DeepTvFeature.REMOTE_NUMBER_TUNING -> REMOTE_NUMBER_TUNING_ENABLED
        DeepTvFeature.OS_PIP_AUTO_ENTER -> OS_PIP_AUTO_ENTER_ENABLED
    }

    suspend fun toggleDeepTvFeature(feature: DeepTvFeature) {
        val key = keyFor(feature)
        val defaultValue = defaultDeepTvFeatureSettings.isEnabled(feature)
        context.dataStore.edit { settings ->
            val current = settings[key] ?: defaultValue
            settings[key] = !current
            if (feature == DeepTvFeature.OS_PIP_AUTO_ENTER) {
                settings[BACKGROUND_PLAYBACK_MODE] = if (!current) {
                    com.beeregg2001.komorebi.data.BackgroundPlaybackMode.PIP.preferenceValue
                } else {
                    com.beeregg2001.komorebi.data.BackgroundPlaybackMode.OFF.preferenceValue
                }
            }
        }
    }

    suspend fun setBackgroundPlaybackMode(mode: com.beeregg2001.komorebi.data.BackgroundPlaybackMode) {
        context.dataStore.edit { settings ->
            settings[BACKGROUND_PLAYBACK_MODE] = mode.preferenceValue
            settings[OS_PIP_AUTO_ENTER_ENABLED] =
                (mode == com.beeregg2001.komorebi.data.BackgroundPlaybackMode.PIP)
        }
    }

    val dataBroadcastingSettings: Flow<DataBroadcastingSettings> = context.dataStore.data.map { prefs ->
        val rawZip = prefs[DATA_BROADCASTING_ZIPCODE].orEmpty()
        val normalizedZip = DataBroadcastingSettings.normalizeZipcode(rawZip).orEmpty()
        val prefectureCode = prefs[DATA_BROADCASTING_PREFECTURE_CODE]?.toIntOrNull()
            ?.takeIf { DataBroadcastingPrefectures.findByCode(it) != null }
        DataBroadcastingSettings(
            allowExternalNetwork = prefs[DATA_BROADCASTING_ALLOW_EXTERNAL_NETWORK] ?: false,
            zipcode = normalizedZip,
            prefectureCode = prefectureCode,
            virtualRemoteMode = DataBroadcastingVirtualRemoteMode.fromPreference(
                prefs[DATA_BROADCASTING_VIRTUAL_REMOTE_MODE]
            ),
            preloadB24InBackground = prefs[DATA_BROADCASTING_PRELOAD_B24] ?: false,
        )
    }

    suspend fun setDataBroadcastingPreloadB24(enabled: Boolean) {
        context.dataStore.edit { settings ->
            settings[DATA_BROADCASTING_PRELOAD_B24] = enabled
        }
    }

    suspend fun setDataBroadcastingAllowExternalNetwork(enabled: Boolean) {
        context.dataStore.edit { settings ->
            settings[DATA_BROADCASTING_ALLOW_EXTERNAL_NETWORK] = enabled
        }
    }

    suspend fun setDataBroadcastingZipcode(zipcode: String) {
        val normalized = DataBroadcastingSettings.normalizeZipcode(zipcode)
            ?: throw IllegalArgumentException(androidx.core.content.ContextCompat.getContextForLanguage(context).getString(R.string.settings_broadcast_zipcode_invalid))
        context.dataStore.edit { settings ->
            if (normalized.isEmpty()) {
                settings.remove(DATA_BROADCASTING_ZIPCODE)
            } else {
                settings[DATA_BROADCASTING_ZIPCODE] = normalized
            }
        }
    }

    suspend fun setDataBroadcastingPrefectureCode(code: Int?) {
        context.dataStore.edit { settings ->
            if (code == null || DataBroadcastingPrefectures.findByCode(code) == null) {
                settings.remove(DATA_BROADCASTING_PREFECTURE_CODE)
            } else {
                settings[DATA_BROADCASTING_PREFECTURE_CODE] = code.toString()
            }
        }
    }

    suspend fun setDataBroadcastingVirtualRemoteMode(mode: DataBroadcastingVirtualRemoteMode) {
        context.dataStore.edit { settings ->
            settings[DATA_BROADCASTING_VIRTUAL_REMOTE_MODE] = mode.preferenceValue
        }
    }
    val screensaverEnabled: Flow<Boolean> =
        context.dataStore.data.map { it[SCREENSAVER_ENABLED] ?: false }
    val screensaverTimeoutMinutes: Flow<Int> =
        context.dataStore.data.map { it[SCREENSAVER_TIMEOUT_MINUTES] ?: 5 }
    val screensaverPlayerTimeoutMinutes: Flow<Int> =
        context.dataStore.data.map { it[SCREENSAVER_PLAYER_TIMEOUT_MINUTES] ?: 10 }
    val screensaverPlayerStyle: Flow<String> =
        context.dataStore.data.map { it[SCREENSAVER_PLAYER_STYLE] ?: "SLIDESHOW" }
    val playerEndSleepMinutes: Flow<Int> =
        context.dataStore.data.map { it[PLAYER_END_SLEEP_MINUTES] ?: 60 }
    val screensaverSleepMinutes: Flow<Int> =
        context.dataStore.data.map { it[SCREENSAVER_SLEEP_MINUTES] ?: 0 }
    val noSignalAllowSleep: Flow<Boolean> =
        context.dataStore.data.map { it[NO_SIGNAL_ALLOW_SLEEP] ?: false }
    val screensaverIntervalSeconds: Flow<Int> =
        context.dataStore.data.map { it[SCREENSAVER_INTERVAL_SECONDS] ?: 30 }
    val screensaverTransition: Flow<String> =
        context.dataStore.data.map { it[SCREENSAVER_TRANSITION] ?: "FADE" }
    val screensaverImageUris: Flow<String> =
        context.dataStore.data.map { it[SCREENSAVER_IMAGE_URIS] ?: "[]" }
    val screensaverShowUpcoming: Flow<Boolean> =
        context.dataStore.data.map { it[SCREENSAVER_SHOW_UPCOMING] ?: false }
    val availableStreamQualities: Flow<String> =
        context.dataStore.data.map { it[AVAILABLE_STREAM_QUALITIES] ?: "" }

    val activeProfileIdFlow: Flow<String> = context.dataStore.data.map { it.activeProfileId() }

    val allSmbServers: Flow<List<com.beeregg2001.komorebi.data.smb.SmbServer>> =
        context.dataStore.data.map { it.storedSmbServers() }

    val visibleSmbServers: Flow<List<com.beeregg2001.komorebi.data.smb.SmbServer>> =
        context.dataStore.data.map { it.visibleSmbServers() }

    // Active profile visible SMB servers JSON
    val smbServerList: Flow<String> = visibleSmbServers.map { SharedGson.instance.toJson(it) }

    // ★ 追加: 番組表設定の読み込み (デフォルト: 7ch, 等倍サイズ)
    val epgColumnCount: Flow<String> = context.dataStore.data.map { it[EPG_COLUMN_COUNT] ?: "7" }
    val epgFontSizeScale: Flow<String> = context.dataStore.data.map { it[EPG_FONT_SIZE_SCALE] ?: "1.0" }
    val epgVisibleHours: Flow<String> = context.dataStore.data.map { it[EPG_VISIBLE_HOURS] ?: "6" }
    val debugMenuEnabled: Flow<Boolean> = context.dataStore.data.map { it[DEBUG_MENU_ENABLED] ?: false }
    val playerDrmEnabled: Flow<Boolean> = context.dataStore.data.map { prefs ->
        val debugEnabled = prefs[DEBUG_MENU_ENABLED] ?: false
        if (!debugEnabled) false else (prefs[PLAYER_DRM_ENABLED] ?: false)
    }

    val notificationOngoingCollapsed: Flow<Boolean> =
        context.dataStore.data.map { it[NOTIFICATION_ONGOING_COLLAPSED] ?: false }
    val notificationSeenOngoingSignatures: Flow<Map<String, String>> =
        context.dataStore.data.map { parseSeenOngoingSignaturesJson(it[NOTIFICATION_SEEN_ONGOING_SIGNATURES]) }

    suspend fun setNotificationOngoingCollapsed(collapsed: Boolean) {
        saveBoolean(NOTIFICATION_ONGOING_COLLAPSED, collapsed)
    }

    suspend fun saveNotificationSeenOngoingSignatures(signatures: Map<String, String>) {
        context.dataStore.edit { settings ->
            settings[NOTIFICATION_SEEN_ONGOING_SIGNATURES] = SharedGson.instance.toJson(signatures)
        }
    }

    val jellyfinEnabled: Flow<Boolean> = context.dataStore.data.map { it[JELLYFIN_ENABLED] ?: false }
    val jellyfinUrl: Flow<String> = context.dataStore.data.map {
        ConnectionSourcePolicy.normalizeJellyfinUrl(it[JELLYFIN_URL].orEmpty())
    }
    val jellyfinUsername: Flow<String> = context.dataStore.data.map { it[JELLYFIN_USERNAME] ?: "" }
    val jellyfinUserId: Flow<String> = context.dataStore.data.map { it[JELLYFIN_USER_ID] ?: "" }
    val jellyfinAccessToken: Flow<String> = context.dataStore.data.map { it[JELLYFIN_ACCESS_TOKEN] ?: "" }
    val jellyfinDeviceId: Flow<String> = context.dataStore.data.map { it[JELLYFIN_DEVICE_ID] ?: "" }
    val jellyfinSettings: Flow<JellyfinSettingsSnapshot> = context.dataStore.data.map {
        it.toJellyfinSettingsSnapshot()
    }

    suspend fun saveDebugMenuEnabled(enabled: Boolean) {
        saveBoolean(DEBUG_MENU_ENABLED, enabled)
    }

    suspend fun savePlayerDrmEnabled(enabled: Boolean) {
        saveBoolean(PLAYER_DRM_ENABLED, enabled)
    }

    suspend fun saveString(
        key: androidx.datastore.preferences.core.Preferences.Key<String>,
        value: String
    ) = networkSettingsMutex.withLock {
        lateinit var editedPrefs: Preferences
        val saved = context.dataStore.edit { settings ->
            settings[key] = value
            if (key in setOf(BACKEND_TYPE, KONOMI_IP, KONOMI_PORT, EDCB_IP, EDCB_PORT, EPGSTATION_IP, EPGSTATION_PORT, MIRAKURUN_IP, MIRAKURUN_PORT)) {
                settings[BACKEND_TYPE] = settings.resolvedBackendType()
            }
            if (key.name in accountKeys) settings.syncAccount(KomorebiAccount(context))
            editedPrefs = settings
        }
            .networkConfiguration()
        cloudflareAccessConfiguration.first { it == saved }
        when (key) {
            KONOMI_IP, KONOMI_PORT -> _settingsMutations.tryEmit(
                SettingsMutation.SharedKonomiChanged(
                    ip = editedPrefs[KONOMI_IP].orEmpty(),
                    port = editedPrefs[KONOMI_PORT] ?: "7000",
                ),
            )
            APP_THEME, STARTUP_TAB, HOME_PICKUP_GENRE, HOME_PICKUP_TIME, DEFAULT_RECORD_LIST_VIEW ->
                _settingsMutations.tryEmit(SettingsMutation.UiPreferencesChanged(editedPrefs.toProfileUiPreferences()))
        }
    }

    suspend fun saveBoolean(
        key: androidx.datastore.preferences.core.Preferences.Key<Boolean>,
        value: Boolean
    ) {
        val edited = context.dataStore.edit { settings -> settings[key] = value }
        if (key in uiPreferenceBooleanKeys) {
            _settingsMutations.tryEmit(SettingsMutation.UiPreferencesChanged(edited.toProfileUiPreferences()))
        }
    }

    suspend fun connectionSettings(): ConnectionSettingsSnapshot =
        connectionStore.connectionSettings()

    suspend fun storedSmbPassword(serverId: String): String =
        connectionStore.storedSmbPassword(serverId)

    suspend fun saveSmbServer(
        server: com.beeregg2001.komorebi.data.smb.SmbServer,
        isOwnerOrElevated: Boolean? = null,
    ) = connectionStore.saveSmbServer(server, isOwnerOrElevated)

    suspend fun deleteSmbServer(
        serverId: String,
        isOwnerOrElevated: Boolean? = null,
    ) = connectionStore.deleteSmbServer(serverId, isOwnerOrElevated)

    suspend fun normalizeLegacySmbServers(defaultOwnerId: String = DEFAULT_OWNER_PROFILE_ID) =
        connectionStore.normalizeLegacySmbServers(defaultOwnerId)

    suspend fun deletePrivateSmbServersForProfile(profileId: String) =
        connectionStore.deletePrivateSmbServersForProfile(profileId)

    /** All source fields and the main system become visible in one DataStore transaction. */
    suspend fun saveConnectionSettings(
        snapshot: ConnectionSettingsSnapshot,
        jellyfinUserId: String? = null,
        isOwnerOrElevated: Boolean? = null,
        beforeCommit: () -> Unit = {},
    ): ConnectionSettingsSnapshot = connectionStore.saveConnectionSettings(
        snapshot = snapshot,
        jellyfinUserId = jellyfinUserId,
        isOwnerOrElevated = isOwnerOrElevated,
        beforeCommit = beforeCommit,
    )

    suspend fun saveHeaderProfiles(
        headerProfiles: ConnectionHeaderProfiles,
    ): ConnectionHeaderProfiles = connectionStore.saveHeaderProfiles(headerProfiles)

    suspend fun saveInt(
        key: androidx.datastore.preferences.core.Preferences.Key<Int>,
        value: Int
    ) {
        context.dataStore.edit { settings -> settings[key] = value }
    }

    suspend fun saveHomeQuickShortcutsJson(json: String) {
        val edited = context.dataStore.edit { settings -> settings[HOME_QUICK_SHORTCUTS] = json }
        _settingsMutations.tryEmit(SettingsMutation.UiPreferencesChanged(edited.toProfileUiPreferences()))
    }

    suspend fun clearHomeQuickShortcuts() {
        val edited = context.dataStore.edit { settings -> settings.remove(HOME_QUICK_SHORTCUTS) }
        _settingsMutations.tryEmit(SettingsMutation.UiPreferencesChanged(edited.toProfileUiPreferences()))
    }

    suspend fun getOrCreateJellyfinDeviceId(): String =
        connectionStore.getOrCreateJellyfinDeviceId()

    suspend fun jellyfinSettingsSnapshot(): JellyfinSettingsSnapshot =
        connectionStore.jellyfinSettingsSnapshot()

    val expiredSessions: Flow<Pair<Boolean, Boolean>> = context.dataStore.data.map { settings ->
        val jellyfin = (settings[JELLYFIN_ENABLED] == true) && (
            settings[JELLYFIN_SESSION_EXPIRED] ?: (
                !settings[JELLYFIN_USERNAME].isNullOrBlank() && settings[JELLYFIN_ACCESS_TOKEN].isNullOrBlank()
            )
        )
        val honomi = (settings[HONOMI_SESSION_EXPIRED] == true) &&
            (settings[BACKEND_TYPE] ?: "KONOMITV") == "KONOMITV"
        jellyfin to honomi
    }

    suspend fun setHonomiSessionExpired(expired: Boolean) {
        context.dataStore.edit { it[HONOMI_SESSION_EXPIRED] = expired }
        _settingsMutations.tryEmit(SettingsMutation.HonomiSessionExpired(expired))
    }

    suspend fun dismissJellyfinSessionExpired() =
        connectionStore.dismissJellyfinSessionExpired()

    suspend fun expireJellyfinSession(authorization: String, origin: String) =
        connectionStore.expireJellyfinSession(authorization, origin)

    suspend fun saveJellyfinCredentials(
        url: String,
        username: String,
        userId: String,
        accessToken: String,
        deviceId: String? = null,
        enabled: Boolean = true,
    ): JellyfinSettingsSnapshot = connectionStore.saveJellyfinCredentials(
        url = url,
        username = username,
        userId = userId,
        accessToken = accessToken,
        deviceId = deviceId,
        enabled = enabled,
    )

    suspend fun saveJellyfinUrl(rawUrl: String): JellyfinSettingsSnapshot =
        connectionStore.saveJellyfinUrl(rawUrl)

    suspend fun setJellyfinEnabled(enabled: Boolean) =
        connectionStore.setJellyfinEnabled(enabled)

    suspend fun clearJellyfinCredentials(keepUrl: Boolean = false) =
        connectionStore.clearJellyfinCredentials(keepUrl)

    suspend fun applyProfileProjection(
        profile: UserProfile,
        registry: ProfileRegistry,
    ): CloudflareAccessConfiguration =
        profileProjectionStore.applyProfileProjection(profile, registry)

    suspend fun setActiveProfileOwnerFlag(isOwner: Boolean) =
        profileProjectionStore.setActiveProfileOwnerFlag(isOwner)

    suspend fun markLegacyProfileMigrationActive(
        profileId: String = DEFAULT_OWNER_PROFILE_ID,
        isOwner: Boolean = true,
    ) = profileProjectionStore.markLegacyProfileMigrationActive(profileId, isOwner)

    suspend fun captureCurrentProfileUiPreferences(): ProfileUiPreferences =
        profileProjectionStore.captureCurrentProfileUiPreferences()

    suspend fun readLegacyProfileMigrationSeed(): LegacyProfileMigrationSeed =
        profileProjectionStore.readLegacyProfileMigrationSeed()

    suspend fun getStreamSourceUrl(source: com.beeregg2001.komorebi.data.model.StreamSource): String =
        connectionStore.getStreamSourceUrl(source)

    suspend fun getEdcbFullUrl(): String =
        connectionStore.getEdcbFullUrl()

    suspend fun getStartupTabOnce(): String {
        val preferences = context.dataStore.data.first()
        val storedTab = preferences[STARTUP_TAB]
        if (storedTab == LEGACY_BASEBALL_STARTUP_TAB || preferences.contains(LEGACY_FAVORITE_BASEBALL_TEAMS)) {
            context.dataStore.edit { currentPreferences ->
                if (currentPreferences[STARTUP_TAB] == LEGACY_BASEBALL_STARTUP_TAB) {
                    currentPreferences[STARTUP_TAB] = DEFAULT_STARTUP_TAB
                }
                if (currentPreferences.contains(LEGACY_FAVORITE_BASEBALL_TEAMS)) {
                    currentPreferences.remove(LEGACY_FAVORITE_BASEBALL_TEAMS)
                }
            }
        }
        return normalizeStartupTab(storedTab)
    }

    suspend fun getBackendConfig(source: com.beeregg2001.komorebi.data.model.StreamSource): com.beeregg2001.komorebi.data.model.BackendConfig =
        connectionStore.getBackendConfig(source)
}

internal fun androidx.datastore.preferences.core.Preferences.toCloudflareAccessConfiguration(): CloudflareAccessConfiguration {
    val prefs = this
    return CloudflareAccessConfiguration(
        backendBaseUrl = com.beeregg2001.komorebi.common.UrlBuilder.formatBaseUrl(
            prefs[SettingsRepository.KONOMI_IP] ?: "https://192-168-xxx-xxx.local.konomi.tv",
            prefs[SettingsRepository.KONOMI_PORT] ?: "7000", "https",
        ),
    )
}

@androidx.annotation.Keep
data class JellyfinSettingsSnapshot(
    val enabled: Boolean = false,
    val url: String = "",
    val username: String = "",
    val userId: String = "",
    val accessToken: String = "",
    val deviceId: String = "",
) {
    val isConfigured: Boolean
        get() = enabled && url.isNotBlank() && accessToken.isNotBlank()
}

internal fun androidx.datastore.preferences.core.Preferences.toJellyfinSettingsSnapshot(): JellyfinSettingsSnapshot =
    JellyfinSettingsSnapshot(
        enabled = this[SettingsRepository.JELLYFIN_ENABLED] ?: false,
        url = ConnectionSourcePolicy.normalizeJellyfinUrl(this[SettingsRepository.JELLYFIN_URL].orEmpty()),
        username = this[SettingsRepository.JELLYFIN_USERNAME].orEmpty(),
        userId = this[SettingsRepository.JELLYFIN_USER_ID].orEmpty(),
        accessToken = this[SettingsRepository.JELLYFIN_ACCESS_TOKEN].orEmpty(),
        deviceId = this[SettingsRepository.JELLYFIN_DEVICE_ID].orEmpty(),
    )
