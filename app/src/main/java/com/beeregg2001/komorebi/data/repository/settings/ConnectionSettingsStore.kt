package com.beeregg2001.komorebi.data.repository.settings

import android.content.Context
import androidx.core.content.ContextCompat
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import com.beeregg2001.komorebi.R
import com.beeregg2001.komorebi.common.UrlBuilder
import com.beeregg2001.komorebi.data.ConnectionHeaderProfiles
import com.beeregg2001.komorebi.data.ConnectionSettingsSnapshot
import com.beeregg2001.komorebi.data.ConnectionSource
import com.beeregg2001.komorebi.data.ConnectionSourcePolicy
import com.beeregg2001.komorebi.data.ConnectionSourceSettings
import com.beeregg2001.komorebi.data.JellyfinSettingsSnapshot
import com.beeregg2001.komorebi.data.SettingsRepository
import com.beeregg2001.komorebi.data.account.KomorebiAccount
import com.beeregg2001.komorebi.data.activeProfileId
import com.beeregg2001.komorebi.data.activeProfileIsOwner
import com.beeregg2001.komorebi.data.api.interceptor.CloudflareAccessConfiguration
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinAuthHeader
import com.beeregg2001.komorebi.data.api.jellyfin.toServerConfig
import com.beeregg2001.komorebi.data.connectionSettingsSnapshot
import com.beeregg2001.komorebi.data.model.BackendConfig
import com.beeregg2001.komorebi.data.model.StreamSource
import com.beeregg2001.komorebi.data.network.HeaderProfileBackends
import com.beeregg2001.komorebi.data.network.HeaderProfileConfiguration
import com.beeregg2001.komorebi.data.network.HeaderProfileSettings
import com.beeregg2001.komorebi.data.network.HeaderProfileTarget
import com.beeregg2001.komorebi.data.network.LocalNetworkTls
import com.beeregg2001.komorebi.data.profile.DEFAULT_OWNER_PROFILE_ID
import com.beeregg2001.komorebi.data.resolve
import com.beeregg2001.komorebi.data.storedSmbServers
import com.beeregg2001.komorebi.data.toCloudflareAccessConfiguration
import com.beeregg2001.komorebi.data.toConnectionHeaderProfiles
import com.beeregg2001.komorebi.data.toJellyfinSettingsSnapshot
import com.beeregg2001.komorebi.data.visibleSmbServers
import com.beeregg2001.komorebi.util.SharedGson
import com.beeregg2001.komorebi.data.smb.SmbServer
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.util.UUID

internal class ConnectionSettingsStore(
    private val context: Context,
    private val dataStore: DataStore<Preferences>,
    private val mutex: Mutex,
    private val awaitNetworkConfig: suspend (CloudflareAccessConfiguration) -> Unit,
    private val emitMutation: (SettingsRepository.SettingsMutation) -> Unit,
) {
    fun buildNetworkConfiguration(prefs: Preferences): CloudflareAccessConfiguration {
        val sharedProfiles = KomorebiAccount(context).readHeaderProfiles() ?: HeaderProfileSettings()
        val effectiveAssignments = sharedProfiles.assignments.toMutableMap()

        if (prefs[SettingsRepository.HONOMI_USE_SHARED_SERVER] == false) {
            val customId = prefs[SettingsRepository.HONOMI_CUSTOM_HEADER_PROFILE_ID]?.takeIf { it.isNotBlank() }
            if (customId != null && sharedProfiles.profiles.any { it.id == customId }) {
                effectiveAssignments[HeaderProfileBackends.KONOMITV] = customId
            } else {
                effectiveAssignments.remove(HeaderProfileBackends.KONOMITV)
            }
        }

        if (prefs[SettingsRepository.JELLYFIN_USE_SHARED_SERVER] == false) {
            val customId = prefs[SettingsRepository.JELLYFIN_CUSTOM_HEADER_PROFILE_ID]?.takeIf { it.isNotBlank() }
            if (customId != null && sharedProfiles.profiles.any { it.id == customId }) {
                effectiveAssignments[HeaderProfileBackends.JELLYFIN] = customId
            } else {
                effectiveAssignments.remove(HeaderProfileBackends.JELLYFIN)
            }
        }

        val effectiveProfiles = sharedProfiles.copy(assignments = effectiveAssignments)
        fun target(id: String, host: String, port: String, scheme: String) =
            HeaderProfileTarget(id, UrlBuilder.formatBaseUrl(host, port, scheme))
        val edcbPort = prefs[SettingsRepository.EDCB_HTTP_PORT] ?: "5510"
        return prefs.toCloudflareAccessConfiguration().copy(
            headerProfiles = HeaderProfileConfiguration(
                effectiveProfiles,
                listOf(
                    target(HeaderProfileBackends.KONOMITV, prefs[SettingsRepository.KONOMI_IP].orEmpty(), prefs[SettingsRepository.KONOMI_PORT] ?: "7000", "https"),
                    target(HeaderProfileBackends.MIRAKURUN, prefs[SettingsRepository.MIRAKURUN_IP].orEmpty(), prefs[SettingsRepository.MIRAKURUN_PORT] ?: "40772", "http"),
                    target(
                        HeaderProfileBackends.EDCB,
                        prefs[SettingsRepository.EDCB_IP].orEmpty(),
                        edcbPort.removeSuffix("s"),
                        if (edcbPort == "5511" || edcbPort.endsWith("s")) "https" else "http",
                    ),
                    target(HeaderProfileBackends.EPGSTATION, prefs[SettingsRepository.EPGSTATION_IP].orEmpty(), prefs[SettingsRepository.EPGSTATION_PORT] ?: "8888", "http"),
                    target(HeaderProfileBackends.JELLYFIN, prefs[SettingsRepository.JELLYFIN_URL].orEmpty(), "443", "https"),
                ),
            )
        )
    }

    suspend fun connectionSettings(): ConnectionSettingsSnapshot =
        dataStore.data.first().let { prefs ->
            prefs.connectionSettingsSnapshot(KomorebiAccount(context).readHeaderProfiles() ?: HeaderProfileSettings())
        }

    suspend fun storedSmbPassword(serverId: String): String =
        if (serverId.isBlank()) ""
        else dataStore.data.first().visibleSmbServers().firstOrNull { it.id == serverId }?.password.orEmpty()

    suspend fun saveSmbServer(
        server: SmbServer,
        isOwnerOrElevated: Boolean? = null,
    ) = mutex.withLock {
        dataStore.edit { settings ->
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
            settings[SettingsRepository.SMB_SERVER_LIST] = SharedGson.instance.toJson(currentList)
            settings.syncAccount(KomorebiAccount(context))
        }
    }

    suspend fun deleteSmbServer(
        serverId: String,
        isOwnerOrElevated: Boolean? = null,
    ) = mutex.withLock {
        dataStore.edit { settings ->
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
            settings[SettingsRepository.SMB_SERVER_LIST] = SharedGson.instance.toJson(updated)
            settings.syncAccount(KomorebiAccount(context))
        }
    }

    suspend fun normalizeLegacySmbServers(defaultOwnerId: String = DEFAULT_OWNER_PROFILE_ID) =
        mutex.withLock {
            dataStore.edit { settings ->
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
                    settings[SettingsRepository.SMB_SERVER_LIST] = SharedGson.instance.toJson(normalized)
                    settings.syncAccount(KomorebiAccount(context))
                }
            }
        }

    suspend fun deletePrivateSmbServersForProfile(profileId: String) =
        mutex.withLock {
            dataStore.edit { settings ->
                val currentList = settings.storedSmbServers()
                val updated = currentList.filterNot { !it.effectiveShared && it.ownerProfileId == profileId }
                if (updated.size != currentList.size) {
                    settings[SettingsRepository.SMB_SERVER_LIST] = SharedGson.instance.toJson(updated)
                    settings.syncAccount(KomorebiAccount(context))
                }
            }
        }

    suspend fun saveConnectionSettings(
        snapshot: ConnectionSettingsSnapshot,
        jellyfinUserId: String? = null,
        isOwnerOrElevated: Boolean? = null,
        beforeCommit: () -> Unit = {},
    ): ConnectionSettingsSnapshot = mutex.withLock {
        val localizedContext = ContextCompat.getContextForLanguage(context)
        val sources = requireNotNull(snapshot.sources) {
            localizedContext.getString(R.string.settings_connection_sources_required)
        }
        val networkSources = ConnectionSource.entries.filter { it != ConnectionSource.TIF }
        require(
            sources.size == networkSources.size &&
                sources.map { it.id }.toSet() == networkSources.map { it.backend }.toSet()
        ) {
            localizedContext.getString(R.string.settings_connection_source_invalid)
        }
        fun port(value: String?, http: Boolean = false): String {
            val numeric = if (http) value?.trim()?.removeSuffix("s") else value?.trim()
            require(numeric?.toIntOrNull() in 1..65535) {
                localizedContext.getString(R.string.settings_connection_port_invalid)
            }
            return value!!.trim()
        }
        val normalized = sources.associate { source ->
            val host = requireNotNull(source.host) {
                localizedContext.getString(R.string.settings_connection_host_required)
            }.trim()
            require(host.none(Char::isWhitespace) && host != ConnectionSourcePolicy.KONOMI_PLACEHOLDER) {
                localizedContext.getString(R.string.settings_connection_host_invalid)
            }
            source.id to ConnectionSourceSettings(
                source.id,
                ConnectionSource.entries.first { it.backend == source.id }.label,
                host = host,
                port = port(source.port),
                httpPort = if (source.id == "EDCB") port(source.httpPort, http = true) else null,
            )
        }
        val k = normalized.getValue("KONOMITV")
        val e = normalized.getValue("EDCB")
        val epg = normalized.getValue("EPGSTATION")
        val m = normalized.getValue("MIRAKURUN_ONLY")
        val configured = ConnectionSourcePolicy.configured(k.host, k.port, e.host, e.port, epg.host, epg.port, m.host, m.port)
        val jellyfin = snapshot.jellyfin
        val jellyfinRawUrl = jellyfin.url.trim()
        val jellyfinNormalizedUrl = ConnectionSourcePolicy.normalizeJellyfinUrl(jellyfinRawUrl)
        if (jellyfin.enabled || jellyfinRawUrl.isNotEmpty()) {
            require(jellyfinNormalizedUrl.isNotBlank()) {
                localizedContext.getString(R.string.settings_connection_jellyfin_url_example)
            }
        }
        require(configured.isNotEmpty() || snapshot.mainSystem == "TIF" || jellyfin.enabled) {
            localizedContext.getString(R.string.settings_connection_source_required)
        }
        require(
            snapshot.mainSystem == "TIF" ||
                configured.size == 1 ||
                configured.any { it.backend == snapshot.mainSystem } ||
                (configured.isEmpty() && jellyfin.enabled),
        ) {
            localizedContext.getString(R.string.settings_connection_main_source_invalid)
        }
        require(snapshot.preferredSource in listOf("KONOMITV", "EDCB", "MIRAKURUN")) {
            localizedContext.getString(R.string.settings_connection_preferred_source_invalid)
        }
        require(snapshot.edcbRecordPlayMethod in listOf("DIRECT", "API")) {
            localizedContext.getString(R.string.settings_connection_recording_method_invalid)
        }
        require(snapshot.smbServers.map { it.id }.toSet().size == snapshot.smbServers.size) {
            localizedContext.getString(R.string.settings_connection_smb_duplicate)
        }
        snapshot.smbServers.forEach {
            require(it.id.isNotBlank() && it.name.isNotBlank() && it.ip.isNotBlank() && it.ip.none(Char::isWhitespace)) {
                localizedContext.getString(R.string.settings_connection_smb_fields_required)
            }
            port(it.port)
        }
        val account = KomorebiAccount(context)
        val previousProfiles = account.readHeaderProfiles() ?: HeaderProfileSettings()
        val profiles = snapshot.headerProfiles.resolve(previousProfiles, context)
        lateinit var savedJellyfinSnapshot: JellyfinSettingsSnapshot
        val saved = dataStore.edit {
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
                    SmbServer(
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
                    SmbServer(
                        id = server.id,
                        name = server.name.trim(),
                        ip = server.ip.trim(),
                        port = server.port.trim(),
                        user = server.user,
                        password = resolvedPassword,
                        isShared = server.isShared,
                        ownerProfileId = server.ownerProfileId ?: old?.ownerProfileId ?: activeId,
                    )
                }
            }
            val smb = mergedVisibleSmb + hiddenPrivateOthers

            beforeCommit()
            it[SettingsRepository.KONOMI_IP] = k.host
            it[SettingsRepository.KONOMI_PORT] = k.port
            it[SettingsRepository.EDCB_IP] = e.host
            it[SettingsRepository.EDCB_PORT] = e.port
            it[SettingsRepository.EDCB_HTTP_PORT] = e.httpPort!!
            it[SettingsRepository.EPGSTATION_IP] = epg.host
            it[SettingsRepository.EPGSTATION_PORT] = epg.port
            it[SettingsRepository.MIRAKURUN_IP] = m.host
            it[SettingsRepository.MIRAKURUN_PORT] = m.port
            it[SettingsRepository.BACKEND_TYPE] = ConnectionSourcePolicy.resolve(snapshot.mainSystem, configured)
            it[SettingsRepository.PREFERRED_STREAM_SOURCE] = snapshot.preferredSource
            it[SettingsRepository.EDCB_RECORD_PLAY_METHOD] = snapshot.edcbRecordPlayMethod
            it[SettingsRepository.TRUST_LOCAL_SELF_SIGNED_CERTS] = snapshot.trustLocalSelfSignedCerts
            LocalNetworkTls.setEnabled(snapshot.trustLocalSelfSignedCerts)
            it[SettingsRepository.SMB_SERVER_LIST] = SharedGson.instance.toJson(smb)
            if (!jellyfin.enabled && jellyfinRawUrl.isEmpty()) {
                it[SettingsRepository.JELLYFIN_ENABLED] = false
                it.remove(SettingsRepository.JELLYFIN_URL)
                it.remove(SettingsRepository.JELLYFIN_USERNAME)
                it.remove(SettingsRepository.JELLYFIN_USER_ID)
                it.remove(SettingsRepository.JELLYFIN_ACCESS_TOKEN)
            } else {
                val previousUrl = ConnectionSourcePolicy.normalizeJellyfinUrl(it[SettingsRepository.JELLYFIN_URL].orEmpty())
                it[SettingsRepository.JELLYFIN_ENABLED] = jellyfin.enabled
                it[SettingsRepository.JELLYFIN_URL] = jellyfinNormalizedUrl
                it[SettingsRepository.JELLYFIN_USERNAME] = jellyfin.username.trim()
                val submittedToken = jellyfin.apiToken?.trim()
                if (submittedToken != null) {
                    if (submittedToken.isNotEmpty()) {
                        it[SettingsRepository.JELLYFIN_ACCESS_TOKEN] = submittedToken
                    } else {
                        it.remove(SettingsRepository.JELLYFIN_ACCESS_TOKEN)
                        it.remove(SettingsRepository.JELLYFIN_USER_ID)
                    }
                } else if (previousUrl != jellyfinNormalizedUrl) {
                    it.remove(SettingsRepository.JELLYFIN_ACCESS_TOKEN)
                    it.remove(SettingsRepository.JELLYFIN_USER_ID)
                }
                if (jellyfinUserId != null) {
                    it[SettingsRepository.JELLYFIN_USER_ID] = jellyfinUserId.trim()
                }
                if (jellyfin.enabled && it[SettingsRepository.JELLYFIN_DEVICE_ID].isNullOrBlank()) {
                    it[SettingsRepository.JELLYFIN_DEVICE_ID] = UUID.randomUUID().toString()
                }
            }
            account.saveHeaderProfiles(profiles)
            it.syncAccount(account)
            it[HEADER_PROFILES_REVISION] = (it[HEADER_PROFILES_REVISION] ?: 0L) + 1L
            savedJellyfinSnapshot = it.toJellyfinSettingsSnapshot()
        }
        awaitNetworkConfig(buildNetworkConfiguration(saved))
        emitMutation(
            SettingsRepository.SettingsMutation.ConnectionSettingsSaved(
                konomiIp = k.host,
                konomiPort = k.port,
                jellyfin = savedJellyfinSnapshot,
            ),
        )
        saved.connectionSettingsSnapshot(profiles)
    }

    suspend fun saveHeaderProfiles(
        headerProfiles: ConnectionHeaderProfiles,
    ): ConnectionHeaderProfiles = mutex.withLock {
        val account = KomorebiAccount(context)
        val previousProfiles = account.readHeaderProfiles() ?: HeaderProfileSettings()
        val resolved = headerProfiles.resolve(previousProfiles, context)
        val saved = dataStore.edit {
            account.saveHeaderProfiles(resolved)
            it.syncAccount(account)
            it[HEADER_PROFILES_REVISION] = (it[HEADER_PROFILES_REVISION] ?: 0L) + 1L
        }
        awaitNetworkConfig(buildNetworkConfiguration(saved))
        resolved.toConnectionHeaderProfiles()
    }

    suspend fun getOrCreateJellyfinDeviceId(): String = mutex.withLock {
        val existing = dataStore.data.first()[SettingsRepository.JELLYFIN_DEVICE_ID].orEmpty().trim()
        if (existing.isNotBlank()) return@withLock existing
        val generated = UUID.randomUUID().toString()
        dataStore.edit { settings ->
            val current = settings[SettingsRepository.JELLYFIN_DEVICE_ID].orEmpty().trim()
            if (current.isBlank()) {
                settings[SettingsRepository.JELLYFIN_DEVICE_ID] = generated
            }
            settings.syncAccount(KomorebiAccount(context))
        }
        dataStore.data.first()[SettingsRepository.JELLYFIN_DEVICE_ID].orEmpty().ifBlank { generated }
    }

    suspend fun jellyfinSettingsSnapshot(): JellyfinSettingsSnapshot =
        dataStore.data.first().toJellyfinSettingsSnapshot()

    suspend fun dismissJellyfinSessionExpired() {
        val edited = dataStore.edit { it[SettingsRepository.JELLYFIN_SESSION_EXPIRED] = false }
        emitMutation(
            SettingsRepository.SettingsMutation.JellyfinChanged(
                snapshot = edited.toJellyfinSettingsSnapshot(),
                expired = false,
            ),
        )
    }

    suspend fun expireJellyfinSession(authorization: String, origin: String) = mutex.withLock {
        var expiredChanged = false
        lateinit var snapshot: JellyfinSettingsSnapshot
        dataStore.edit { settings ->
            val config = settings.toJellyfinSettingsSnapshot().toServerConfig()
            val url = config.normalizedUrl.toHttpUrlOrNull()
            if (config.isReady && url != null &&
                "${url.scheme}://${url.host}:${url.port}" == origin &&
                JellyfinAuthHeader.build(config) == authorization
            ) {
                settings.remove(SettingsRepository.JELLYFIN_ACCESS_TOKEN)
                settings.remove(SettingsRepository.JELLYFIN_USER_ID)
                settings[SettingsRepository.JELLYFIN_SESSION_EXPIRED] = true
                settings.syncAccount(KomorebiAccount(context))
                expiredChanged = true
            }
            snapshot = settings.toJellyfinSettingsSnapshot()
        }
        if (expiredChanged) {
            emitMutation(
                SettingsRepository.SettingsMutation.JellyfinChanged(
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
    ): JellyfinSettingsSnapshot = mutex.withLock {
        val normalizedUrl = ConnectionSourcePolicy.normalizeJellyfinUrl(url)
        require(normalizedUrl.isNotBlank()) {
            ContextCompat.getContextForLanguage(context).getString(R.string.settings_jellyfin_url_invalid)
        }
        val cleanToken = accessToken.trim()
        require(cleanToken.isNotBlank()) {
            ContextCompat.getContextForLanguage(context).getString(R.string.settings_jellyfin_token_empty)
        }
        lateinit var snapshot: JellyfinSettingsSnapshot
        val saved = dataStore.edit { settings ->
            val resolvedDeviceId = deviceId?.trim()?.takeIf { it.isNotBlank() }
                ?: settings[SettingsRepository.JELLYFIN_DEVICE_ID]?.trim()?.takeIf { it.isNotBlank() }
                ?: UUID.randomUUID().toString()
            settings[SettingsRepository.JELLYFIN_ENABLED] = enabled
            settings[SettingsRepository.JELLYFIN_URL] = normalizedUrl
            settings[SettingsRepository.JELLYFIN_USERNAME] = username.trim()
            settings[SettingsRepository.JELLYFIN_USER_ID] = userId.trim()
            settings[SettingsRepository.JELLYFIN_ACCESS_TOKEN] = cleanToken
            settings[SettingsRepository.JELLYFIN_SESSION_EXPIRED] = false
            settings[SettingsRepository.JELLYFIN_DEVICE_ID] = resolvedDeviceId
            settings.syncAccount(KomorebiAccount(context))
            snapshot = settings.toJellyfinSettingsSnapshot()
        }.let(::buildNetworkConfiguration)
        awaitNetworkConfig(saved)
        emitMutation(
            SettingsRepository.SettingsMutation.JellyfinChanged(
                snapshot = snapshot,
                expired = false,
            ),
        )
        snapshot
    }

    suspend fun saveJellyfinUrl(rawUrl: String): JellyfinSettingsSnapshot = mutex.withLock {
        val trimmed = rawUrl.trim()
        lateinit var snapshot: JellyfinSettingsSnapshot
        var sessionExpired = false
        val saved = if (trimmed.isEmpty()) {
            dataStore.edit { settings ->
                settings[SettingsRepository.JELLYFIN_ENABLED] = false
                settings[SettingsRepository.JELLYFIN_SESSION_EXPIRED] = false
                settings.remove(SettingsRepository.JELLYFIN_URL)
                settings.remove(SettingsRepository.JELLYFIN_USERNAME)
                settings.remove(SettingsRepository.JELLYFIN_USER_ID)
                settings.remove(SettingsRepository.JELLYFIN_ACCESS_TOKEN)
                settings.syncAccount(KomorebiAccount(context))
                snapshot = settings.toJellyfinSettingsSnapshot()
                sessionExpired = false
            }.let(::buildNetworkConfiguration)
        } else {
            val normalizedUrl = ConnectionSourcePolicy.normalizeJellyfinUrl(trimmed)
            require(normalizedUrl.isNotBlank()) {
                ContextCompat.getContextForLanguage(context).getString(R.string.settings_connection_jellyfin_url_example)
            }
            dataStore.edit { settings ->
                val previousUrl = ConnectionSourcePolicy.normalizeJellyfinUrl(settings[SettingsRepository.JELLYFIN_URL].orEmpty())
                settings[SettingsRepository.JELLYFIN_URL] = normalizedUrl
                if (previousUrl != normalizedUrl) {
                    settings[SettingsRepository.JELLYFIN_ENABLED] = false
                    settings[SettingsRepository.JELLYFIN_SESSION_EXPIRED] = false
                    settings.remove(SettingsRepository.JELLYFIN_USERNAME)
                    settings.remove(SettingsRepository.JELLYFIN_USER_ID)
                    settings.remove(SettingsRepository.JELLYFIN_ACCESS_TOKEN)
                }
                settings.syncAccount(KomorebiAccount(context))
                snapshot = settings.toJellyfinSettingsSnapshot()
                sessionExpired = settings[SettingsRepository.JELLYFIN_SESSION_EXPIRED] ?: false
            }.let(::buildNetworkConfiguration)
        }
        awaitNetworkConfig(saved)
        emitMutation(
            SettingsRepository.SettingsMutation.JellyfinChanged(
                snapshot = snapshot,
                expired = sessionExpired,
                urlExplicitlyChanged = true,
            ),
        )
        snapshot
    }

    suspend fun setJellyfinEnabled(enabled: Boolean) = mutex.withLock {
        lateinit var snapshot: JellyfinSettingsSnapshot
        var sessionExpired = false
        dataStore.edit { settings ->
            settings[SettingsRepository.JELLYFIN_ENABLED] = enabled
            settings.syncAccount(KomorebiAccount(context))
            snapshot = settings.toJellyfinSettingsSnapshot()
            sessionExpired = settings[SettingsRepository.JELLYFIN_SESSION_EXPIRED] ?: false
        }
        emitMutation(
            SettingsRepository.SettingsMutation.JellyfinChanged(
                snapshot = snapshot,
                expired = sessionExpired,
            ),
        )
    }

    suspend fun clearJellyfinCredentials(keepUrl: Boolean = false) = mutex.withLock {
        lateinit var snapshot: JellyfinSettingsSnapshot
        val saved = dataStore.edit { settings ->
            settings[SettingsRepository.JELLYFIN_ENABLED] = false
            settings[SettingsRepository.JELLYFIN_SESSION_EXPIRED] = false
            if (!keepUrl) {
                settings.remove(SettingsRepository.JELLYFIN_URL)
            }
            settings.remove(SettingsRepository.JELLYFIN_USERNAME)
            settings.remove(SettingsRepository.JELLYFIN_USER_ID)
            settings.remove(SettingsRepository.JELLYFIN_ACCESS_TOKEN)
            settings.syncAccount(KomorebiAccount(context))
            snapshot = settings.toJellyfinSettingsSnapshot()
        }.let(::buildNetworkConfiguration)
        awaitNetworkConfig(saved)
        emitMutation(
            SettingsRepository.SettingsMutation.JellyfinChanged(
                snapshot = snapshot,
                expired = false,
            ),
        )
    }

    suspend fun getStreamSourceUrl(source: StreamSource): String {
        val config = getBackendConfig(source)
        return UrlBuilder.formatBaseUrl(config.ip, config.port, "http")
    }

    suspend fun getEdcbFullUrl(): String {
        val prefs = dataStore.data.first()
        val ip = prefs[SettingsRepository.EDCB_IP] ?: ""
        val port = prefs[SettingsRepository.EDCB_HTTP_PORT] ?: "5510"
        if (ip.isEmpty()) return ""
        val protocol = if (port == "5511" || port.endsWith("s")) "https" else "http"
        return UrlBuilder.formatBaseUrl(ip, port.removeSuffix("s"), protocol)
    }

    suspend fun getBackendConfig(source: StreamSource): BackendConfig {
        val prefs = dataStore.data.first()
        return when (source) {
            StreamSource.EPGSTATION -> BackendConfig.EpgStation(
                ip = prefs[SettingsRepository.EPGSTATION_IP].orEmpty(),
                port = prefs[SettingsRepository.EPGSTATION_PORT] ?: "8888",
            )

            StreamSource.KONOMITV -> BackendConfig.KonomiTv(
                ip = prefs[SettingsRepository.KONOMI_IP] ?: "",
                port = prefs[SettingsRepository.KONOMI_PORT] ?: "7000",
            )

            StreamSource.MIRAKURUN -> BackendConfig.Mirakurun(
                ip = prefs[SettingsRepository.MIRAKURUN_IP] ?: "",
                port = prefs[SettingsRepository.MIRAKURUN_PORT] ?: "40772",
            )

            StreamSource.EDCB -> BackendConfig.Edcb(
                ip = prefs[SettingsRepository.EDCB_IP] ?: "",
                port = prefs[SettingsRepository.EDCB_PORT] ?: "4510",
            )
        }
    }
}
