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
import androidx.datastore.core.DataMigration
import androidx.datastore.preferences.core.Preferences
import com.beeregg2001.komorebi.data.account.AccountRecoverySummary
import com.beeregg2001.komorebi.data.account.KomorebiAccount
import com.beeregg2001.komorebi.data.account.shouldPromptAccountRecovery
import com.beeregg2001.komorebi.data.account.summarizeRecoverableAccount
import com.beeregg2001.komorebi.data.profile.DEFAULT_OWNER_PROFILE_ID
import com.beeregg2001.komorebi.data.profile.PROFILE_REGISTRY_JSON
import com.beeregg2001.komorebi.data.profile.ProfileRegistry
import com.beeregg2001.komorebi.data.profile.ProfileUiPreferences
import com.beeregg2001.komorebi.data.profile.UserProfile
import com.beeregg2001.komorebi.data.profile.profileDataStore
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
import com.beeregg2001.komorebi.data.network.HeaderProfileConfiguration
import com.beeregg2001.komorebi.data.network.HeaderProfileTarget
import com.beeregg2001.komorebi.data.network.legacyCloudflareProfile
import com.beeregg2001.komorebi.data.api.jellyfin.isReady
import com.beeregg2001.komorebi.data.api.jellyfin.toServerConfig
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinAuthHeader
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.Flow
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

private val ACCOUNT_MIGRATED = booleanPreferencesKey("system_account_migrated")
private val ACCOUNT_CREATED = booleanPreferencesKey("system_account_created")
private val PENDING_ACCOUNT_RECOVERY = booleanPreferencesKey("pending_account_recovery")
private val accountKeys = listOf("backend_type", "edcb_ip", "edcb_port", "edcb_http_port", "edcb_record_play_method", "epgstation_ip", "epgstation_port", "konomi_ip", "konomi_port", "mirakurun_ip", "mirakurun_port", "preferred_stream_source", "smb_server_list", "jellyfin_url", "jellyfin_username", "jellyfin_user_id", "jellyfin_access_token", "jellyfin_device_id")

private fun Preferences.accountSettings(): Map<String, String> = accountKeys.mapNotNull { key ->
    this[stringPreferencesKey(key)]?.let { key to it }
}.toMap() + listOfNotNull(this[SettingsRepository.JELLYFIN_ENABLED]?.let { "jellyfin_enabled" to it.toString() }).toMap()

internal fun Preferences.isPrimaryBackendConfigured(): Boolean {
    val backend = resolvedBackendType()
    return when (backend) {
        "TIF" -> true
        "EPGSTATION" -> !this[SettingsRepository.EPGSTATION_IP].isNullOrBlank()
        else -> configuredConnectionSources().any { it.backend == backend }
    }
}

private fun Preferences.hasConfiguredSettings(): Boolean =
    isPrimaryBackendConfigured() ||
        configuredConnectionSources().isNotEmpty() ||
        toJellyfinSettingsSnapshot().isReady

private fun androidx.datastore.preferences.core.MutablePreferences.syncAccount(account: KomorebiAccount) {
    val values = accountSettings().toMutableMap()
    val existing = account.read()
    val profiles = existing?.profiles
    if (this[SettingsRepository.HONOMI_USE_SHARED_SERVER] == false && profiles != null) {
        if (profiles.sharedKonomiIp.isNotBlank()) values["konomi_ip"] = profiles.sharedKonomiIp
        else values.remove("konomi_ip")
        if (profiles.sharedKonomiPort.isNotBlank()) values["konomi_port"] = profiles.sharedKonomiPort
        else values.remove("konomi_port")
    }
    if (this[SettingsRepository.JELLYFIN_USE_SHARED_SERVER] == false && profiles != null) {
        if (profiles.sharedJellyfinUrl.isNotBlank()) values["jellyfin_url"] = profiles.sharedJellyfinUrl
        else values.remove("jellyfin_url")
    }
    val configured = hasConfiguredSettings()
    if (existing != null || (this[ACCOUNT_CREATED] != true && configured)) {
        account.update(create = existing == null) { it.copy(settings = values) }
        this[ACCOUNT_CREATED] = true
    }
}

private class AccountSettingsMigration(context: Context) : DataMigration<Preferences> {
    private val account = KomorebiAccount(context)
    override suspend fun shouldMigrate(currentData: Preferences): Boolean = currentData[ACCOUNT_MIGRATED] != true
    override suspend fun migrate(currentData: Preferences): Preferences {
        val result = currentData.toMutablePreferences()
        val record = account.read()
        if (shouldPromptAccountRecovery(currentData.hasConfiguredSettings(), record)) {
            result[PENDING_ACCOUNT_RECOVERY] = true
        } else {
            result[PENDING_ACCOUNT_RECOVERY] = false
            result.syncAccount(account)
        }
        result[ACCOUNT_MIGRATED] = true
        return result
    }
    override suspend fun cleanUp() = Unit
}

private val HEADER_PROFILES_MIGRATED = booleanPreferencesKey("header_profiles_migrated")
private val HEADER_PROFILES_REVISION = longPreferencesKey("header_profiles_revision")

private class CloudflareProfileMigration(context: Context) : DataMigration<Preferences> {
    private val account = KomorebiAccount(context)
    override suspend fun shouldMigrate(currentData: Preferences): Boolean = currentData[HEADER_PROFILES_MIGRATED] != true
    override suspend fun migrate(currentData: Preferences): Preferences {
        val record = account.read()
        if (record?.headerProfiles == null) {
            val id = currentData[SettingsRepository.CF_ACCESS_CLIENT_ID] ?: record?.settings?.get("cf_access_client_id").orEmpty()
            val secret = currentData[SettingsRepository.CF_ACCESS_CLIENT_SECRET] ?: record?.settings?.get("cf_access_client_secret").orEmpty()
            if (id.isNotBlank() && secret.isNotBlank()) account.saveHeaderProfiles(legacyCloudflareProfile(id, secret))
        }
        account.update { it.copy(settings = it.settings - "cf_access_client_id" - "cf_access_client_secret") }
        return currentData.toMutablePreferences().apply {
            remove(SettingsRepository.CF_ACCESS_CLIENT_ID)
            remove(SettingsRepository.CF_ACCESS_CLIENT_SECRET)
            this[HEADER_PROFILES_MIGRATED] = true
        }
    }
    override suspend fun cleanUp() = Unit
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

    private fun Preferences.networkConfiguration(): CloudflareAccessConfiguration {
        val sharedProfiles = KomorebiAccount(context).readHeaderProfiles() ?: HeaderProfileSettings()
        val effectiveAssignments = sharedProfiles.assignments.toMutableMap()

        if (this[HONOMI_USE_SHARED_SERVER] == false) {
            val customId = this[HONOMI_CUSTOM_HEADER_PROFILE_ID]?.takeIf { it.isNotBlank() }
            if (customId != null && sharedProfiles.profiles.any { it.id == customId }) {
                effectiveAssignments[HeaderProfileBackends.KONOMITV] = customId
            } else {
                effectiveAssignments.remove(HeaderProfileBackends.KONOMITV)
            }
        }

        if (this[JELLYFIN_USE_SHARED_SERVER] == false) {
            val customId = this[JELLYFIN_CUSTOM_HEADER_PROFILE_ID]?.takeIf { it.isNotBlank() }
            if (customId != null && sharedProfiles.profiles.any { it.id == customId }) {
                effectiveAssignments[HeaderProfileBackends.JELLYFIN] = customId
            } else {
                effectiveAssignments.remove(HeaderProfileBackends.JELLYFIN)
            }
        }

        val effectiveProfiles = sharedProfiles.copy(assignments = effectiveAssignments)
        fun target(id: String, host: String, port: String, scheme: String) =
            HeaderProfileTarget(id, UrlBuilder.formatBaseUrl(host, port, scheme))
        val edcbPort = this[EDCB_HTTP_PORT] ?: "5510"
        return toCloudflareAccessConfiguration().copy(headerProfiles = HeaderProfileConfiguration(effectiveProfiles, listOf(
            target(HeaderProfileBackends.KONOMITV, this[KONOMI_IP].orEmpty(), this[KONOMI_PORT] ?: "7000", "https"),
            target(HeaderProfileBackends.MIRAKURUN, this[MIRAKURUN_IP].orEmpty(), this[MIRAKURUN_PORT] ?: "40772", "http"),
            target(HeaderProfileBackends.EDCB, this[EDCB_IP].orEmpty(), edcbPort.removeSuffix("s"),
                if (edcbPort == "5511" || edcbPort.endsWith("s")) "https" else "http"),
            target(HeaderProfileBackends.EPGSTATION, this[EPGSTATION_IP].orEmpty(), this[EPGSTATION_PORT] ?: "8888", "http"),
            target(HeaderProfileBackends.JELLYFIN, this[JELLYFIN_URL].orEmpty(), "443", "https"),
        )))
    }
    private val _cloudflareAccessConfiguration = MutableStateFlow(CloudflareAccessConfiguration())
    private val cloudflareAccessReady = CompletableDeferred<CloudflareAccessConfiguration>()
    val cloudflareAccessConfiguration: StateFlow<CloudflareAccessConfiguration>
        get() {
            if (!cloudflareAccessReady.isCompleted) {
                kotlinx.coroutines.runBlocking { cloudflareAccessReady.await() }
            }
            return _cloudflareAccessConfiguration.asStateFlow()
        }

    suspend fun awaitCloudflareAccessConfiguration(): CloudflareAccessConfiguration =
        cloudflareAccessReady.await()

    init {
        settingsScope.launch(Dispatchers.IO) {
            try {
                this@SettingsRepository.context.dataStore.data.collect { prefs ->
                    val config = prefs.networkConfiguration()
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

    val isInitialized: Flow<Boolean> = context.dataStore.data
        .map { preferences ->
            preferences.isPrimaryBackendConfigured() || preferences.toJellyfinSettingsSnapshot().isReady
        }

    suspend fun isPrimaryBackendConfigured(): Boolean =
        context.dataStore.data.first().isPrimaryBackendConfigured()

    val isPendingAccountRecovery: Flow<Boolean> = context.dataStore.data
        .map { it[PENDING_ACCOUNT_RECOVERY] == true }

    fun readRecoverableAccountSummary(): AccountRecoverySummary =
        summarizeRecoverableAccount(KomorebiAccount(context).read())

    suspend fun restoreFromSystemAccount() = networkSettingsMutex.withLock {
        val record = KomorebiAccount(context).read()
        val restoredProfiles = record?.profiles?.takeIf { it.profiles.isNotEmpty() }
        if (restoredProfiles != null) {
            context.profileDataStore.edit { store ->
                store[PROFILE_REGISTRY_JSON] = SharedGson.instance.toJson(restoredProfiles)
            }
        }
        val saved = context.dataStore.edit { settings ->
            if (record != null && record.settings.isNotEmpty()) {
                record.settings.forEach { (key, value) ->
                    if (key == "jellyfin_enabled") settings[JELLYFIN_ENABLED] = value.toBooleanStrict()
                    else settings[stringPreferencesKey(key)] = value
                }
                settings[ACCOUNT_CREATED] = true
            }
            if (restoredProfiles != null) {
                val activeRestored = restoredProfiles.activeOrDefault()
                if (activeRestored != null) {
                    settings.applyProfileProjectionToPrefs(activeRestored, restoredProfiles)
                }
            }
            settings[PENDING_ACCOUNT_RECOVERY] = false
        }.networkConfiguration()
        cloudflareAccessConfiguration.first { it == saved }
    }

    @androidx.annotation.VisibleForTesting
    internal suspend fun clearForTesting() = networkSettingsMutex.withLock {
        KomorebiAccount(context).update { KomorebiAccount.Record() }
        context.profileDataStore.edit { it.clear() }
        val saved = context.dataStore.edit { it.clear() }.networkConfiguration()
        cloudflareAccessConfiguration.first { it == saved }
    }

    suspend fun discardSystemAccountAndStartFresh() = networkSettingsMutex.withLock {
        KomorebiAccount(context).update { KomorebiAccount.Record() }
        context.profileDataStore.edit { it.clear() }
        context.dataStore.edit { settings ->
            settings[ACCOUNT_CREATED] = false
            settings[PENDING_ACCOUNT_RECOVERY] = false
        }
    }

    val backendType: Flow<String> = context.dataStore.data.map { it.resolvedBackendType() }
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

    val allSmbServers: Flow<List<com.beeregg2001.komorebi.viewmodel.SmbServer>> =
        context.dataStore.data.map { it.storedSmbServers() }

    val visibleSmbServers: Flow<List<com.beeregg2001.komorebi.viewmodel.SmbServer>> =
        context.dataStore.data.map { it.visibleSmbServers() }

    // Active profile visible SMB servers JSON
    val smbServerList: Flow<String> = visibleSmbServers.map { SharedGson.instance.toJson(it) }

    // ★ 追加: 番組表設定の読み込み (デフォルト: 7ch, 等倍サイズ)
    val epgColumnCount: Flow<String> = context.dataStore.data.map { it[EPG_COLUMN_COUNT] ?: "7" }
    val epgFontSizeScale: Flow<String> = context.dataStore.data.map { it[EPG_FONT_SIZE_SCALE] ?: "1.0" }
    val epgVisibleHours: Flow<String> = context.dataStore.data.map { it[EPG_VISIBLE_HOURS] ?: "6" }
    val debugMenuEnabled: Flow<Boolean> = context.dataStore.data.map { it[DEBUG_MENU_ENABLED] ?: false }
    val playerDrmEnabled: Flow<Boolean> = context.dataStore.data.map { it[PLAYER_DRM_ENABLED] ?: true }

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
            if (key in setOf(BACKEND_TYPE, KONOMI_IP, KONOMI_PORT, EDCB_IP, EDCB_PORT, MIRAKURUN_IP, MIRAKURUN_PORT)) {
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
        context.dataStore.data.first().let { prefs ->
            prefs.connectionSettingsSnapshot(KomorebiAccount(context).readHeaderProfiles() ?: HeaderProfileSettings())
        }

    suspend fun storedSmbPassword(serverId: String): String =
        if (serverId.isBlank()) ""
        else context.dataStore.data.first().visibleSmbServers().firstOrNull { it.id == serverId }?.password.orEmpty()

    suspend fun saveSmbServer(
        server: com.beeregg2001.komorebi.viewmodel.SmbServer,
        isOwnerOrElevated: Boolean? = null,
    ) = networkSettingsMutex.withLock {
        context.dataStore.edit { settings ->
            val activeId = settings.activeProfileId()
            val ownerAllowed = isOwnerOrElevated ?: settings.activeProfileIsOwner()
            val currentList = settings.storedSmbServers().toMutableList()
            val existingIndex = currentList.indexOfFirst { it.id == server.id }
            val existing = if (existingIndex >= 0) currentList[existingIndex] else null

            if (existing != null && !existing.isVisibleTo(activeId)) {
                throw IllegalArgumentException("他のプロフィールの専用 SMB 設定は変更できません。")
            }

            val normalized = if (!ownerAllowed) {
                if (existing != null && existing.effectiveShared) {
                    throw IllegalArgumentException("共有 SMB の編集にはオーナー権限が必要です。")
                }
                if (server.isShared == true) {
                    throw IllegalArgumentException("共有 SMB の作成にはオーナー権限が必要です。")
                }
                server.copy(
                    isShared = false,
                    ownerProfileId = existing?.ownerProfileId ?: activeId,
                )
            } else {
                server.copy(
                    ownerProfileId = server.ownerProfileId ?: existing?.ownerProfileId ?: activeId,
                )
            }

            if (existingIndex >= 0) {
                currentList[existingIndex] = normalized
            } else {
                currentList.add(normalized)
            }
            settings[SMB_SERVER_LIST] = SharedGson.instance.toJson(currentList)
            settings.syncAccount(KomorebiAccount(context))
        }
    }

    suspend fun deleteSmbServer(
        serverId: String,
        isOwnerOrElevated: Boolean? = null,
    ) = networkSettingsMutex.withLock {
        context.dataStore.edit { settings ->
            val activeId = settings.activeProfileId()
            val ownerAllowed = isOwnerOrElevated ?: settings.activeProfileIsOwner()
            val currentList = settings.storedSmbServers()
            val existing = currentList.firstOrNull { it.id == serverId } ?: return@edit
            if (!existing.isVisibleTo(activeId)) {
                throw IllegalArgumentException("他のプロフィールの専用 SMB 設定は削除できません。")
            }
            if (!ownerAllowed && existing.effectiveShared) {
                throw IllegalArgumentException("共有 SMB の削除にはオーナー権限が必要です。")
            }
            val updated = currentList.filterNot { it.id == serverId }
            settings[SMB_SERVER_LIST] = SharedGson.instance.toJson(updated)
            settings.syncAccount(KomorebiAccount(context))
        }
    }

    suspend fun normalizeLegacySmbServers(defaultOwnerId: String = DEFAULT_OWNER_PROFILE_ID) =
        networkSettingsMutex.withLock {
            context.dataStore.edit { settings ->
                val currentList = settings.storedSmbServers()
                if (currentList.isEmpty()) return@edit
                val normalized = currentList.map { server ->
                    if (server.isShared == null || server.ownerProfileId == null) {
                        server.copy(
                            isShared = server.isShared ?: true,
                            ownerProfileId = server.ownerProfileId ?: defaultOwnerId,
                        )
                    } else {
                        server
                    }
                }
                if (normalized != currentList) {
                    settings[SMB_SERVER_LIST] = SharedGson.instance.toJson(normalized)
                    settings.syncAccount(KomorebiAccount(context))
                }
            }
        }

    suspend fun deletePrivateSmbServersForProfile(profileId: String) =
        networkSettingsMutex.withLock {
            context.dataStore.edit { settings ->
                val currentList = settings.storedSmbServers()
                val updated = currentList.filterNot { !it.effectiveShared && it.ownerProfileId == profileId }
                if (updated.size != currentList.size) {
                    settings[SMB_SERVER_LIST] = SharedGson.instance.toJson(updated)
                    settings.syncAccount(KomorebiAccount(context))
                }
            }
        }

    /** All source fields and the main system become visible in one DataStore transaction. */
    suspend fun saveConnectionSettings(
        snapshot: ConnectionSettingsSnapshot,
        jellyfinUserId: String? = null,
        isOwnerOrElevated: Boolean? = null,
        beforeCommit: () -> Unit = {},
    ): ConnectionSettingsSnapshot = networkSettingsMutex.withLock {
        val sources = requireNotNull(snapshot.sources) { androidx.core.content.ContextCompat.getContextForLanguage(context).getString(R.string.settings_connection_sources_required) }
        val networkSources = ConnectionSource.entries.filter { it != ConnectionSource.TIF }
        require(sources.size == networkSources.size &&
            sources.map { it.id }.toSet() == networkSources.map { it.backend }.toSet()) {
            androidx.core.content.ContextCompat.getContextForLanguage(context).getString(R.string.settings_connection_source_invalid)
        }
        fun port(value: String?, http: Boolean = false): String {
            val numeric = if (http) value?.trim()?.removeSuffix("s") else value?.trim()
            require(numeric?.toIntOrNull() in 1..65535) { androidx.core.content.ContextCompat.getContextForLanguage(context).getString(R.string.settings_connection_port_invalid) }
            return value!!.trim()
        }
        val normalized = sources.associate { source ->
            val host = requireNotNull(source.host) { androidx.core.content.ContextCompat.getContextForLanguage(context).getString(R.string.settings_connection_host_required) }.trim()
            require(host.none(Char::isWhitespace) && host != ConnectionSourcePolicy.KONOMI_PLACEHOLDER) {
                androidx.core.content.ContextCompat.getContextForLanguage(context).getString(R.string.settings_connection_host_invalid)
            }
            source.id to ConnectionSourceSettings(source.id, ConnectionSource.entries.first { it.backend == source.id }.label,
                host = host, port = port(source.port),
                httpPort = if (source.id == "EDCB") port(source.httpPort, http = true) else null)
        }
        val k = normalized.getValue("KONOMITV")
        val e = normalized.getValue("EDCB")
        val m = normalized.getValue("MIRAKURUN_ONLY")
        val configured = ConnectionSourcePolicy.configured(k.host, k.port, e.host, e.port, m.host, m.port)
        val jellyfin = snapshot.jellyfin
        val jellyfinRawUrl = jellyfin.url.trim()
        val jellyfinNormalizedUrl = ConnectionSourcePolicy.normalizeJellyfinUrl(jellyfinRawUrl)
        if (jellyfin.enabled || jellyfinRawUrl.isNotEmpty()) {
            require(jellyfinNormalizedUrl.isNotBlank()) { androidx.core.content.ContextCompat.getContextForLanguage(context).getString(R.string.settings_connection_jellyfin_url_example) }
        }
        require(configured.isNotEmpty() || snapshot.mainSystem == "TIF" || jellyfin.enabled) { androidx.core.content.ContextCompat.getContextForLanguage(context).getString(R.string.settings_connection_source_required) }
        require(
            snapshot.mainSystem == "TIF" ||
                configured.size == 1 ||
                configured.any { it.backend == snapshot.mainSystem } ||
                (configured.isEmpty() && jellyfin.enabled),
        ) {
            androidx.core.content.ContextCompat.getContextForLanguage(context).getString(R.string.settings_connection_main_source_invalid)
        }
        require(snapshot.preferredSource in listOf("KONOMITV", "EDCB", "MIRAKURUN")) { androidx.core.content.ContextCompat.getContextForLanguage(context).getString(R.string.settings_connection_preferred_source_invalid) }
        require(snapshot.edcbRecordPlayMethod in listOf("DIRECT", "API")) { androidx.core.content.ContextCompat.getContextForLanguage(context).getString(R.string.settings_connection_recording_method_invalid) }
        require(snapshot.smbServers.map { it.id }.toSet().size == snapshot.smbServers.size) { androidx.core.content.ContextCompat.getContextForLanguage(context).getString(R.string.settings_connection_smb_duplicate) }
        snapshot.smbServers.forEach {
            require(it.id.isNotBlank() && it.name.isNotBlank() && it.ip.isNotBlank() && it.ip.none(Char::isWhitespace)) {
                androidx.core.content.ContextCompat.getContextForLanguage(context).getString(R.string.settings_connection_smb_fields_required)
            }
            port(it.port)
        }
        val account = KomorebiAccount(context)
        val previousProfiles = account.readHeaderProfiles() ?: HeaderProfileSettings()
        val profiles = snapshot.headerProfiles.resolve(previousProfiles, context)
        lateinit var savedJellyfinSnapshot: JellyfinSettingsSnapshot
        val saved = context.dataStore.edit {
            val activeId = it.activeProfileId()
            val ownerAllowed = isOwnerOrElevated ?: it.activeProfileIsOwner()
            val oldSmbList = it.storedSmbServers()
            val hiddenPrivateOthers = oldSmbList.filter { server -> !server.isVisibleTo(activeId) }
            val hiddenIds = hiddenPrivateOthers.map { server -> server.id }.toSet()
            require(snapshot.smbServers.none { server -> server.id in hiddenIds }) {
                "他のプロフィールの専用 SMB 設定と ID が競合しています。"
            }
            val visibleOldById = oldSmbList.filter { server -> server.isVisibleTo(activeId) }.associateBy { server -> server.id }

            if (!ownerAllowed) {
                val submittedById = snapshot.smbServers.associateBy { server -> server.id }
                visibleOldById.values.filter { old -> old.effectiveShared }.forEach { old ->
                    val submitted = submittedById[old.id]
                        ?: throw IllegalArgumentException("共有 SMB の削除にはオーナー権限が必要です。")
                    if (submitted.isShared == false ||
                        submitted.name.trim() != old.name.trim() ||
                        submitted.ip.trim() != old.ip.trim() ||
                        submitted.port.trim() != old.port.trim() ||
                        submitted.user != old.user ||
                        (submitted.password != null && submitted.password != old.password)
                    ) {
                        throw IllegalArgumentException("共有 SMB の編集にはオーナー権限が必要です。")
                    }
                }
            }

            val mergedVisibleSmb = snapshot.smbServers.map { server ->
                val old = visibleOldById[server.id]
                val resolvedPassword = server.password ?: old?.password.orEmpty()
                if (!ownerAllowed) {
                    if (old == null && server.isShared == true) {
                        throw IllegalArgumentException("共有 SMB の作成にはオーナー権限が必要です。")
                    }
                    if (old != null && !old.effectiveShared && server.isShared == true) {
                        throw IllegalArgumentException("共有 SMB への変更にはオーナー権限が必要です。")
                    }
                    val resolvedShared = if (old?.effectiveShared == true) old.isShared else false
                    val resolvedOwner = old?.ownerProfileId ?: activeId
                    com.beeregg2001.komorebi.viewmodel.SmbServer(
                        id = server.id,
                        name = server.name.trim(),
                        ip = server.ip.trim(),
                        port = server.port.trim(),
                        user = server.user,
                        password = resolvedPassword,
                        isShared = resolvedShared,
                        ownerProfileId = resolvedOwner,
                    )
                } else {
                    com.beeregg2001.komorebi.viewmodel.SmbServer(
                        id = server.id,
                        name = server.name.trim(),
                        ip = server.ip.trim(),
                        port = server.port.trim(),
                        user = server.user,
                        password = resolvedPassword,
                        isShared = server.isShared,
                        ownerProfileId = server.ownerProfileId ?: old?.ownerProfileId,
                    )
                }
            }
            val smb = mergedVisibleSmb + hiddenPrivateOthers

            beforeCommit()
            it[KONOMI_IP] = k.host; it[KONOMI_PORT] = k.port
            it[EDCB_IP] = e.host; it[EDCB_PORT] = e.port; it[EDCB_HTTP_PORT] = e.httpPort!!
            it[MIRAKURUN_IP] = m.host; it[MIRAKURUN_PORT] = m.port
            it[BACKEND_TYPE] = ConnectionSourcePolicy.resolve(snapshot.mainSystem, configured)
            it[PREFERRED_STREAM_SOURCE] = snapshot.preferredSource
            it[EDCB_RECORD_PLAY_METHOD] = snapshot.edcbRecordPlayMethod
            it[TRUST_LOCAL_SELF_SIGNED_CERTS] = snapshot.trustLocalSelfSignedCerts
            com.beeregg2001.komorebi.data.network.LocalNetworkTls.setEnabled(snapshot.trustLocalSelfSignedCerts)
            it[SMB_SERVER_LIST] = SharedGson.instance.toJson(smb)
            if (!jellyfin.enabled && jellyfinRawUrl.isEmpty()) {
                it[JELLYFIN_ENABLED] = false
                it.remove(JELLYFIN_URL)
                it.remove(JELLYFIN_USERNAME)
                it.remove(JELLYFIN_USER_ID)
                it.remove(JELLYFIN_ACCESS_TOKEN)
            } else {
                val previousUrl = ConnectionSourcePolicy.normalizeJellyfinUrl(it[JELLYFIN_URL].orEmpty())
                it[JELLYFIN_ENABLED] = jellyfin.enabled
                it[JELLYFIN_URL] = jellyfinNormalizedUrl
                it[JELLYFIN_USERNAME] = jellyfin.username.trim()
                val submittedToken = jellyfin.apiToken?.trim()
                if (submittedToken != null) {
                    if (submittedToken.isNotEmpty()) {
                        it[JELLYFIN_ACCESS_TOKEN] = submittedToken
                    } else {
                        it.remove(JELLYFIN_ACCESS_TOKEN)
                        it.remove(JELLYFIN_USER_ID)
                    }
                } else if (previousUrl != jellyfinNormalizedUrl) {
                    it.remove(JELLYFIN_ACCESS_TOKEN)
                    it.remove(JELLYFIN_USER_ID)
                }
                if (jellyfinUserId != null) {
                    it[JELLYFIN_USER_ID] = jellyfinUserId.trim()
                }
                if (jellyfin.enabled && it[JELLYFIN_DEVICE_ID].isNullOrBlank()) {
                    it[JELLYFIN_DEVICE_ID] = java.util.UUID.randomUUID().toString()
                }
            }
            account.saveHeaderProfiles(profiles)
            it.syncAccount(account)
            it[HEADER_PROFILES_REVISION] = (it[HEADER_PROFILES_REVISION] ?: 0L) + 1L
            savedJellyfinSnapshot = it.toJellyfinSettingsSnapshot()
        }
        cloudflareAccessConfiguration.first { it == saved.networkConfiguration() }
        _settingsMutations.tryEmit(
            SettingsMutation.ConnectionSettingsSaved(
                konomiIp = k.host,
                konomiPort = k.port,
                jellyfin = savedJellyfinSnapshot,
            ),
        )
        saved.connectionSettingsSnapshot(profiles)
    }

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

    suspend fun getOrCreateJellyfinDeviceId(): String = networkSettingsMutex.withLock {
        val existing = context.dataStore.data.first()[JELLYFIN_DEVICE_ID].orEmpty().trim()
        if (existing.isNotBlank()) return@withLock existing
        val generated = java.util.UUID.randomUUID().toString()
        context.dataStore.edit { settings ->
            val current = settings[JELLYFIN_DEVICE_ID].orEmpty().trim()
            if (current.isBlank()) {
                settings[JELLYFIN_DEVICE_ID] = generated
            }
            settings.syncAccount(KomorebiAccount(context))
        }
        context.dataStore.data.first()[JELLYFIN_DEVICE_ID].orEmpty().ifBlank { generated }
    }

    suspend fun jellyfinSettingsSnapshot(): JellyfinSettingsSnapshot =
        context.dataStore.data.first().toJellyfinSettingsSnapshot()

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

    suspend fun dismissJellyfinSessionExpired() {
        val edited = context.dataStore.edit { it[JELLYFIN_SESSION_EXPIRED] = false }
        _settingsMutations.tryEmit(
            SettingsMutation.JellyfinChanged(
                snapshot = edited.toJellyfinSettingsSnapshot(),
                expired = false,
            ),
        )
    }

    suspend fun expireJellyfinSession(authorization: String, origin: String) = networkSettingsMutex.withLock {
        var expiredChanged = false
        lateinit var snapshot: JellyfinSettingsSnapshot
        context.dataStore.edit { settings ->
            val config = settings.toJellyfinSettingsSnapshot().toServerConfig()
            val url = config.normalizedUrl.toHttpUrlOrNull()
            if (config.isReady && url != null &&
                "${url.scheme}://${url.host}:${url.port}" == origin &&
                JellyfinAuthHeader.build(config) == authorization
            ) {
                settings.remove(JELLYFIN_ACCESS_TOKEN)
                settings.remove(JELLYFIN_USER_ID)
                settings[JELLYFIN_SESSION_EXPIRED] = true
                settings.syncAccount(KomorebiAccount(context))
                expiredChanged = true
            }
            snapshot = settings.toJellyfinSettingsSnapshot()
        }
        if (expiredChanged) {
            _settingsMutations.tryEmit(
                SettingsMutation.JellyfinChanged(
                    snapshot = snapshot,
                    expired = true,
                ),
            )
        }
    }

    suspend fun saveJellyfinCredentials(
        url: String,
        username: String,
        userId: String,
        accessToken: String,
        deviceId: String? = null,
        enabled: Boolean = true,
    ): JellyfinSettingsSnapshot = networkSettingsMutex.withLock {
        val normalizedUrl = ConnectionSourcePolicy.normalizeJellyfinUrl(url)
        require(normalizedUrl.isNotBlank()) { androidx.core.content.ContextCompat.getContextForLanguage(context).getString(R.string.settings_jellyfin_url_invalid) }
        val cleanToken = accessToken.trim()
        require(cleanToken.isNotBlank()) { androidx.core.content.ContextCompat.getContextForLanguage(context).getString(R.string.settings_jellyfin_token_empty) }
        lateinit var snapshot: JellyfinSettingsSnapshot
        val saved = context.dataStore.edit { settings ->
            val resolvedDeviceId = deviceId?.trim()?.takeIf { it.isNotBlank() }
                ?: settings[JELLYFIN_DEVICE_ID]?.trim()?.takeIf { it.isNotBlank() }
                ?: java.util.UUID.randomUUID().toString()
            settings[JELLYFIN_ENABLED] = enabled
            settings[JELLYFIN_URL] = normalizedUrl
            settings[JELLYFIN_USERNAME] = username.trim()
            settings[JELLYFIN_USER_ID] = userId.trim()
            settings[JELLYFIN_ACCESS_TOKEN] = cleanToken
            settings[JELLYFIN_SESSION_EXPIRED] = false
            settings[JELLYFIN_DEVICE_ID] = resolvedDeviceId
            settings.syncAccount(KomorebiAccount(context))
            snapshot = settings.toJellyfinSettingsSnapshot()
        }.networkConfiguration()
        cloudflareAccessConfiguration.first { it == saved }
        _settingsMutations.tryEmit(
            SettingsMutation.JellyfinChanged(
                snapshot = snapshot,
                expired = false,
            ),
        )
        snapshot
    }

    suspend fun saveJellyfinUrl(rawUrl: String): JellyfinSettingsSnapshot = networkSettingsMutex.withLock {
        val trimmed = rawUrl.trim()
        lateinit var snapshot: JellyfinSettingsSnapshot
        var sessionExpired = false
        val saved = if (trimmed.isEmpty()) {
            context.dataStore.edit { settings ->
                settings[JELLYFIN_ENABLED] = false
                settings[JELLYFIN_SESSION_EXPIRED] = false
                settings.remove(JELLYFIN_URL)
                settings.remove(JELLYFIN_USERNAME)
                settings.remove(JELLYFIN_USER_ID)
                settings.remove(JELLYFIN_ACCESS_TOKEN)
                settings.syncAccount(KomorebiAccount(context))
                snapshot = settings.toJellyfinSettingsSnapshot()
                sessionExpired = false
            }.networkConfiguration()
        } else {
            val normalizedUrl = ConnectionSourcePolicy.normalizeJellyfinUrl(trimmed)
            require(normalizedUrl.isNotBlank()) { androidx.core.content.ContextCompat.getContextForLanguage(context).getString(R.string.settings_connection_jellyfin_url_example) }
            context.dataStore.edit { settings ->
                val previousUrl = ConnectionSourcePolicy.normalizeJellyfinUrl(settings[JELLYFIN_URL].orEmpty())
                settings[JELLYFIN_URL] = normalizedUrl
                if (previousUrl != normalizedUrl) {
                    settings[JELLYFIN_ENABLED] = false
                    settings[JELLYFIN_SESSION_EXPIRED] = false
                    settings.remove(JELLYFIN_USERNAME)
                    settings.remove(JELLYFIN_USER_ID)
                    settings.remove(JELLYFIN_ACCESS_TOKEN)
                }
                settings.syncAccount(KomorebiAccount(context))
                snapshot = settings.toJellyfinSettingsSnapshot()
                sessionExpired = settings[JELLYFIN_SESSION_EXPIRED] ?: false
            }.networkConfiguration()
        }
        cloudflareAccessConfiguration.first { it == saved }
        _settingsMutations.tryEmit(
            SettingsMutation.JellyfinChanged(
                snapshot = snapshot,
                expired = sessionExpired,
                urlExplicitlyChanged = true,
            ),
        )
        snapshot
    }

    suspend fun setJellyfinEnabled(enabled: Boolean) = networkSettingsMutex.withLock {
        lateinit var snapshot: JellyfinSettingsSnapshot
        var sessionExpired = false
        context.dataStore.edit { settings ->
            settings[JELLYFIN_ENABLED] = enabled
            settings.syncAccount(KomorebiAccount(context))
            snapshot = settings.toJellyfinSettingsSnapshot()
            sessionExpired = settings[JELLYFIN_SESSION_EXPIRED] ?: false
        }
        _settingsMutations.tryEmit(
            SettingsMutation.JellyfinChanged(
                snapshot = snapshot,
                expired = sessionExpired,
            ),
        )
    }

    suspend fun clearJellyfinCredentials(keepUrl: Boolean = false) = networkSettingsMutex.withLock {
        lateinit var snapshot: JellyfinSettingsSnapshot
        val saved = context.dataStore.edit { settings ->
            settings[JELLYFIN_ENABLED] = false
            settings[JELLYFIN_SESSION_EXPIRED] = false
            if (!keepUrl) {
                settings.remove(JELLYFIN_URL)
            }
            settings.remove(JELLYFIN_USERNAME)
            settings.remove(JELLYFIN_USER_ID)
            settings.remove(JELLYFIN_ACCESS_TOKEN)
            settings.syncAccount(KomorebiAccount(context))
            snapshot = settings.toJellyfinSettingsSnapshot()
        }.networkConfiguration()
        cloudflareAccessConfiguration.first { it == saved }
        _settingsMutations.tryEmit(
            SettingsMutation.JellyfinChanged(
                snapshot = snapshot,
                expired = false,
            ),
        )
    }

    suspend fun applyProfileProjection(
        profile: UserProfile,
        registry: ProfileRegistry,
    ): CloudflareAccessConfiguration = networkSettingsMutex.withLock {
        val saved = context.dataStore.edit { settings ->
            settings.applyProfileProjectionToPrefs(profile, registry)
            settings[HEADER_PROFILES_REVISION] = (settings[HEADER_PROFILES_REVISION] ?: 0L) + 1L
        }.networkConfiguration()
        cloudflareAccessConfiguration.first { it == saved }
        saved
    }

    suspend fun setActiveProfileOwnerFlag(isOwner: Boolean) {
        context.dataStore.edit { settings ->
            settings[ACTIVE_PROFILE_IS_OWNER] = isOwner
        }
    }

    suspend fun markLegacyProfileMigrationActive(
        profileId: String = DEFAULT_OWNER_PROFILE_ID,
        isOwner: Boolean = true,
    ) = networkSettingsMutex.withLock {
        val saved = context.dataStore.edit { settings ->
            settings[ACTIVE_PROFILE_ID] = profileId
            settings[ACTIVE_PROFILE_IS_OWNER] = isOwner
            settings[HONOMI_USE_SHARED_SERVER] = true
            settings.remove(HONOMI_CUSTOM_HEADER_PROFILE_ID)
            settings[JELLYFIN_USE_SHARED_SERVER] = true
            settings.remove(JELLYFIN_CUSTOM_HEADER_PROFILE_ID)
        }.networkConfiguration()
        cloudflareAccessConfiguration.first { it == saved }
    }

    suspend fun captureCurrentProfileUiPreferences(): ProfileUiPreferences =
        context.dataStore.data.first().toProfileUiPreferences()

    suspend fun readLegacyProfileMigrationSeed(): LegacyProfileMigrationSeed {
        val prefs = context.dataStore.data.first()
        val konomiIp = prefs[KONOMI_IP]?.takeUnless { it == ConnectionSourcePolicy.KONOMI_PLACEHOLDER }.orEmpty()
        val konomiPort = prefs[KONOMI_PORT]?.ifBlank { "7000" } ?: "7000"
        return LegacyProfileMigrationSeed(
            konomiIp = konomiIp,
            konomiPort = konomiPort,
            jellyfin = prefs.toJellyfinSettingsSnapshot(),
            honomiSessionExpired = prefs[HONOMI_SESSION_EXPIRED] ?: false,
            jellyfinSessionExpired = prefs[JELLYFIN_SESSION_EXPIRED] ?: false,
            uiPreferences = prefs.toProfileUiPreferences(),
            hasConfiguredSettings = prefs.hasConfiguredSettings(),
            isPendingAccountRecovery = prefs[PENDING_ACCOUNT_RECOVERY] == true,
        )
    }

    private fun androidx.datastore.preferences.core.MutablePreferences.applyProfileProjectionToPrefs(
        profile: UserProfile,
        registry: ProfileRegistry,
    ) {
        this[ACTIVE_PROFILE_ID] = profile.id
        this[ACTIVE_PROFILE_IS_OWNER] = profile.isOwner

        val (resolvedKonomiIp, resolvedKonomiPort) = profile.honomiAccount.resolveEndpoint(
            sharedIp = registry.sharedKonomiIp,
            sharedPort = registry.sharedKonomiPort,
        )
        if (resolvedKonomiIp.isBlank() || resolvedKonomiIp == ConnectionSourcePolicy.KONOMI_PLACEHOLDER) {
            remove(KONOMI_IP)
        } else {
            this[KONOMI_IP] = resolvedKonomiIp
        }
        this[KONOMI_PORT] = resolvedKonomiPort.ifBlank { "7000" }
        this[HONOMI_USE_SHARED_SERVER] = profile.honomiAccount.useSharedServer
        val honomiHeaderId = profile.honomiAccount.customHeaderProfileId?.takeIf { it.isNotBlank() }
        if (honomiHeaderId == null) remove(HONOMI_CUSTOM_HEADER_PROFILE_ID)
        else this[HONOMI_CUSTOM_HEADER_PROFILE_ID] = honomiHeaderId
        this[HONOMI_SESSION_EXPIRED] = profile.honomiAccount.sessionExpired

        val resolvedJfUrl = ConnectionSourcePolicy.normalizeJellyfinUrl(
            profile.jellyfinAccount.resolveUrl(registry.sharedJellyfinUrl),
        )
        this[JELLYFIN_USE_SHARED_SERVER] = profile.jellyfinAccount.useSharedServer
        val jfHeaderId = profile.jellyfinAccount.customHeaderProfileId?.takeIf { it.isNotBlank() }
        if (jfHeaderId == null) remove(JELLYFIN_CUSTOM_HEADER_PROFILE_ID)
        else this[JELLYFIN_CUSTOM_HEADER_PROFILE_ID] = jfHeaderId
        this[JELLYFIN_ENABLED] = profile.jellyfinAccount.enabled
        if (resolvedJfUrl.isBlank()) remove(JELLYFIN_URL) else this[JELLYFIN_URL] = resolvedJfUrl
        if (profile.jellyfinAccount.username.isBlank()) remove(JELLYFIN_USERNAME) else this[JELLYFIN_USERNAME] = profile.jellyfinAccount.username
        if (profile.jellyfinAccount.userId.isBlank()) remove(JELLYFIN_USER_ID) else this[JELLYFIN_USER_ID] = profile.jellyfinAccount.userId
        if (profile.jellyfinAccount.accessToken.isBlank()) remove(JELLYFIN_ACCESS_TOKEN) else this[JELLYFIN_ACCESS_TOKEN] = profile.jellyfinAccount.accessToken
        if (profile.jellyfinAccount.deviceId.isBlank()) remove(JELLYFIN_DEVICE_ID) else this[JELLYFIN_DEVICE_ID] = profile.jellyfinAccount.deviceId
        this[JELLYFIN_SESSION_EXPIRED] = profile.jellyfinAccount.sessionExpired

        val ui = profile.preferences
        if (ui.appTheme == null) remove(APP_THEME) else this[APP_THEME] = ui.appTheme
        if (ui.startupTab == null) remove(STARTUP_TAB) else this[STARTUP_TAB] = ui.startupTab
        val homeVis = ui.homeSectionVisibility
        if (homeVis == null) {
            uiPreferenceBooleanKeys.filter { it != HIDE_APPS_TAB }.forEach { remove(it) }
        } else {
            this[HOME_SHOW_HISTORY] = homeVis.showHistory
            this[HOME_SHOW_RECENT_RECORDINGS] = homeVis.showRecentRecordings
            this[HOME_SHOW_JELLYFIN_VIDEOS] = homeVis.showJellyfinVideos
            this[HOME_SHOW_JELLYFIN_AUDIO] = homeVis.showJellyfinAudio
            this[HOME_SHOW_LAST_WATCHED] = homeVis.showLastWatched
            this[HOME_SHOW_HOT_CHANNELS] = homeVis.showHotChannels
            this[HOME_SHOW_PICKUP] = homeVis.showPickup
            this[HOME_SHOW_UPCOMING_RESERVES] = homeVis.showUpcomingReserves
        }
        if (ui.homeQuickShortcutsJson == null) remove(HOME_QUICK_SHORTCUTS) else this[HOME_QUICK_SHORTCUTS] = ui.homeQuickShortcutsJson
        if (ui.homePickupGenre == null) remove(HOME_PICKUP_GENRE) else this[HOME_PICKUP_GENRE] = ui.homePickupGenre
        if (ui.homePickupTime == null) remove(HOME_PICKUP_TIME) else this[HOME_PICKUP_TIME] = ui.homePickupTime
        if (ui.defaultRecordListView == null) remove(DEFAULT_RECORD_LIST_VIEW) else this[DEFAULT_RECORD_LIST_VIEW] = ui.defaultRecordListView
        if (ui.hideAppsTab == null) remove(HIDE_APPS_TAB) else this[HIDE_APPS_TAB] = ui.hideAppsTab
    }

    private fun Preferences.toProfileUiPreferences(): ProfileUiPreferences {
        val hasHomeSectionKeys = homeSectionBooleanKeys.any { contains(it) }
        val homeVis = if (hasHomeSectionKeys) {
            HomeSectionVisibility(
                showHistory = this[HOME_SHOW_HISTORY] ?: HomeSection.HISTORY.defaultEnabled,
                showRecentRecordings = this[HOME_SHOW_RECENT_RECORDINGS] ?: HomeSection.RECENT_RECORDINGS.defaultEnabled,
                showJellyfinVideos = this[HOME_SHOW_JELLYFIN_VIDEOS] ?: HomeSection.JELLYFIN_VIDEOS.defaultEnabled,
                showJellyfinAudio = this[HOME_SHOW_JELLYFIN_AUDIO] ?: HomeSection.JELLYFIN_AUDIO.defaultEnabled,
                showLastWatched = this[HOME_SHOW_LAST_WATCHED] ?: HomeSection.LAST_WATCHED.defaultEnabled,
                showHotChannels = this[HOME_SHOW_HOT_CHANNELS] ?: HomeSection.HOT_CHANNELS.defaultEnabled,
                showPickup = this[HOME_SHOW_PICKUP] ?: HomeSection.PICKUP.defaultEnabled,
                showUpcomingReserves = this[HOME_SHOW_UPCOMING_RESERVES] ?: HomeSection.UPCOMING_RESERVES.defaultEnabled,
            )
        } else {
            null
        }
        return ProfileUiPreferences(
            appTheme = this[APP_THEME],
            startupTab = this[STARTUP_TAB],
            homeSectionVisibility = homeVis,
            homeQuickShortcutsJson = this[HOME_QUICK_SHORTCUTS],
            homePickupGenre = this[HOME_PICKUP_GENRE],
            homePickupTime = this[HOME_PICKUP_TIME],
            defaultRecordListView = this[DEFAULT_RECORD_LIST_VIEW],
            hideAppsTab = this[HIDE_APPS_TAB],
        )
    }

    private val homeSectionBooleanKeys = listOf(
        HOME_SHOW_HISTORY,
        HOME_SHOW_RECENT_RECORDINGS,
        HOME_SHOW_JELLYFIN_VIDEOS,
        HOME_SHOW_JELLYFIN_AUDIO,
        HOME_SHOW_LAST_WATCHED,
        HOME_SHOW_HOT_CHANNELS,
        HOME_SHOW_PICKUP,
        HOME_SHOW_UPCOMING_RESERVES,
    )

    private val uiPreferenceBooleanKeys = homeSectionBooleanKeys + HIDE_APPS_TAB

    suspend fun getStreamSourceUrl(source: com.beeregg2001.komorebi.data.model.StreamSource): String {
        val prefs = context.dataStore.data.first()
        var ip = ""
        var port = ""
        when (source) {
            com.beeregg2001.komorebi.data.model.StreamSource.KONOMITV -> {
                ip = prefs[KONOMI_IP] ?: ""
                port = prefs[KONOMI_PORT] ?: "7000"
            }

            com.beeregg2001.komorebi.data.model.StreamSource.MIRAKURUN -> {
                ip = prefs[MIRAKURUN_IP] ?: ""
                port = prefs[MIRAKURUN_PORT] ?: "40772"
            }

            com.beeregg2001.komorebi.data.model.StreamSource.EDCB -> {
                ip = prefs[EDCB_IP] ?: ""
                port = prefs[EDCB_PORT] ?: "4510"
            }
        }
        return com.beeregg2001.komorebi.common.UrlBuilder.formatBaseUrl(ip, port, "http")
    }

    // ★ 修正: 以前は素朴な文字列連結("$ip:$port"等)で組み立てており、
    // スキーム付きURL・末尾スラッシュ付き・ポート込みURLを入力すると不正なURL
    // (例: "https://example.com/:5510"、ポート重複、パスへのポート混入)になっていた。
    // EPGStation側は既にUrlBuilder.formatBaseUrl()でこれらを正しく処理しているため、
    // EDCBも同じ関数に統一する(SSL自動判定のヒューリスティックはそのまま維持)。
    suspend fun getEdcbFullUrl(): String {
        val prefs = context.dataStore.data.first()
        val ip = prefs[EDCB_IP] ?: ""
        val port = prefs[EDCB_HTTP_PORT] ?: "5510"
        if (ip.isEmpty()) return ""
        val protocol = if (port == "5511" || port.endsWith("s")) "https" else "http"
        return com.beeregg2001.komorebi.common.UrlBuilder.formatBaseUrl(ip, port.removeSuffix("s"), protocol)
    }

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

    suspend fun getBackendConfig(source: com.beeregg2001.komorebi.data.model.StreamSource): com.beeregg2001.komorebi.data.model.BackendConfig {
        val prefs = context.dataStore.data.first()
        return when (source) {
            com.beeregg2001.komorebi.data.model.StreamSource.KONOMITV -> com.beeregg2001.komorebi.data.model.BackendConfig.KonomiTv(
                ip = prefs[KONOMI_IP] ?: "", port = prefs[KONOMI_PORT] ?: "7000"
            )

            com.beeregg2001.komorebi.data.model.StreamSource.MIRAKURUN -> com.beeregg2001.komorebi.data.model.BackendConfig.Mirakurun(
                ip = prefs[MIRAKURUN_IP] ?: "", port = prefs[MIRAKURUN_PORT] ?: "40772"
            )

            com.beeregg2001.komorebi.data.model.StreamSource.EDCB -> com.beeregg2001.komorebi.data.model.BackendConfig.Edcb(
                ip = prefs[EDCB_IP] ?: "", port = prefs[EDCB_PORT] ?: "4510"
            )
        }
    }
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
