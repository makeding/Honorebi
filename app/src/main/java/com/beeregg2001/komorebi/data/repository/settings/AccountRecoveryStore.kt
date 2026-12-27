package com.beeregg2001.komorebi.data.repository.settings

import android.content.Context
import androidx.datastore.core.DataMigration
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import com.beeregg2001.komorebi.data.SettingsRepository
import com.beeregg2001.komorebi.data.account.AccountRecoverySummary
import com.beeregg2001.komorebi.data.account.KomorebiAccount
import com.beeregg2001.komorebi.data.account.shouldPromptAccountRecovery
import com.beeregg2001.komorebi.data.account.summarizeRecoverableAccount
import com.beeregg2001.komorebi.data.api.interceptor.CloudflareAccessConfiguration
import com.beeregg2001.komorebi.data.api.jellyfin.isReady
import com.beeregg2001.komorebi.data.configuredConnectionSources
import com.beeregg2001.komorebi.data.isPrimaryBackendConfigured
import com.beeregg2001.komorebi.data.network.legacyCloudflareProfile
import com.beeregg2001.komorebi.data.profile.PROFILE_REGISTRY_JSON
import com.beeregg2001.komorebi.data.profile.ProfileRegistry
import com.beeregg2001.komorebi.data.profile.UserProfile
import com.beeregg2001.komorebi.data.profile.profileDataStore
import com.beeregg2001.komorebi.data.toJellyfinSettingsSnapshot
import com.beeregg2001.komorebi.util.SharedGson
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

internal val ACCOUNT_MIGRATED = booleanPreferencesKey("system_account_migrated")
internal val ACCOUNT_CREATED = booleanPreferencesKey("system_account_created")
internal val PENDING_ACCOUNT_RECOVERY = booleanPreferencesKey("pending_account_recovery")
internal val HEADER_PROFILES_MIGRATED = booleanPreferencesKey("header_profiles_migrated")
internal val HEADER_PROFILES_REVISION = longPreferencesKey("header_profiles_revision")

internal val accountKeys = listOf(
    "backend_type",
    "edcb_ip",
    "edcb_port",
    "edcb_http_port",
    "edcb_record_play_method",
    "epgstation_ip",
    "epgstation_port",
    "konomi_ip",
    "konomi_port",
    "mirakurun_ip",
    "mirakurun_port",
    "preferred_stream_source",
    "smb_server_list",
    "jellyfin_url",
    "jellyfin_username",
    "jellyfin_user_id",
    "jellyfin_access_token",
    "jellyfin_device_id",
)

internal fun Preferences.accountSettings(): Map<String, String> =
    accountKeys.mapNotNull { key ->
        this[stringPreferencesKey(key)]?.let { key to it }
    }.toMap() + listOfNotNull(
        this[SettingsRepository.JELLYFIN_ENABLED]?.let { "jellyfin_enabled" to it.toString() }
    ).toMap()

internal fun Preferences.hasConfiguredSettings(): Boolean =
    isPrimaryBackendConfigured() ||
        configuredConnectionSources().isNotEmpty() ||
        toJellyfinSettingsSnapshot().isReady

internal fun MutablePreferences.syncAccount(account: KomorebiAccount) {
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

internal class AccountSettingsMigration(context: Context) : DataMigration<Preferences> {
    private val account = KomorebiAccount(context)
    override suspend fun shouldMigrate(currentData: Preferences): Boolean =
        currentData[ACCOUNT_MIGRATED] != true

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

internal class CloudflareProfileMigration(context: Context) : DataMigration<Preferences> {
    private val account = KomorebiAccount(context)
    override suspend fun shouldMigrate(currentData: Preferences): Boolean =
        currentData[HEADER_PROFILES_MIGRATED] != true

    override suspend fun migrate(currentData: Preferences): Preferences {
        val record = account.read()
        if (record?.headerProfiles == null) {
            val id = currentData[SettingsRepository.CF_ACCESS_CLIENT_ID]
                ?: record?.settings?.get("cf_access_client_id").orEmpty()
            val secret = currentData[SettingsRepository.CF_ACCESS_CLIENT_SECRET]
                ?: record?.settings?.get("cf_access_client_secret").orEmpty()
            if (id.isNotBlank() && secret.isNotBlank()) {
                account.saveHeaderProfiles(legacyCloudflareProfile(id, secret))
            }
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

internal class AccountRecoveryStore(
    private val context: Context,
    private val dataStore: DataStore<Preferences>,
    private val mutex: Mutex,
    private val buildNetworkConfig: (Preferences) -> CloudflareAccessConfiguration,
    private val awaitNetworkConfig: suspend (CloudflareAccessConfiguration) -> Unit,
) {
    fun readRecoverableAccountSummary(): AccountRecoverySummary =
        summarizeRecoverableAccount(KomorebiAccount(context).read())

    suspend fun restoreFromSystemAccount() = mutex.withLock {
        val record = KomorebiAccount(context).read()
        val restoredProfiles = record?.profiles?.takeIf { it.profiles.isNotEmpty() }
        if (restoredProfiles != null) {
            context.profileDataStore.edit { store ->
                store[PROFILE_REGISTRY_JSON] = SharedGson.instance.toJson(restoredProfiles)
            }
        }
        val saved = dataStore.edit { settings ->
            if (record != null && record.settings.isNotEmpty()) {
                record.settings.forEach { (key, value) ->
                    if (key == "jellyfin_enabled") settings[SettingsRepository.JELLYFIN_ENABLED] = value.toBooleanStrict()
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
        }.let(buildNetworkConfig)
        awaitNetworkConfig(saved)
    }

    suspend fun clearForTesting() = mutex.withLock {
        KomorebiAccount(context).update { KomorebiAccount.Record() }
        context.profileDataStore.edit { it.clear() }
        val saved = dataStore.edit { it.clear() }.let(buildNetworkConfig)
        awaitNetworkConfig(saved)
    }

    suspend fun discardSystemAccountAndStartFresh() = mutex.withLock {
        KomorebiAccount(context).update { KomorebiAccount.Record() }
        context.profileDataStore.edit { it.clear() }
        dataStore.edit { settings ->
            settings[ACCOUNT_CREATED] = false
            settings[PENDING_ACCOUNT_RECOVERY] = false
        }
    }
}
