package com.beeregg2001.komorebi.data

import androidx.datastore.preferences.core.Preferences
import com.beeregg2001.komorebi.util.SharedGson
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import com.beeregg2001.komorebi.data.network.HeaderProfileSettings

enum class ConnectionSource(val backend: String, val label: String) {
    KONOMITV("KONOMITV", "KonomiTV"),
    EDCB("EDCB", "EDCB"),
    EPGSTATION("EPGSTATION", "EPGStation"),
    MIRAKURUN("MIRAKURUN_ONLY", "Mirakurun"),
    TIF("TIF", "TV Input Framework"),
}

/** The same configured-source rule owns the settings choices and the active backend. */
object ConnectionSourcePolicy {
    const val KONOMI_PLACEHOLDER = "https://192-168-xxx-xxx.local.konomi.tv"

    fun configured(konomiIp: String, konomiPort: String, edcbIp: String, edcbPort: String,
                   epgStationIp: String, epgStationPort: String,
                   mirakurunIp: String, mirakurunPort: String): List<ConnectionSource> {
        fun ready(host: String, port: String) = host.isNotBlank() &&
            (moe.huggy.honorebi.data.honolink.HonoLinkPlugin.installed.value || !host.endsWith(".honolink.invalid")) &&
            host.trim() != KONOMI_PLACEHOLDER && port.trim().toIntOrNull() in 1..65535
        return buildList {
            if (ready(konomiIp, konomiPort)) add(ConnectionSource.KONOMITV)
            if (ready(edcbIp, edcbPort)) add(ConnectionSource.EDCB)
            if (ready(epgStationIp, epgStationPort)) add(ConnectionSource.EPGSTATION)
            if (ready(mirakurunIp, mirakurunPort)) add(ConnectionSource.MIRAKURUN)
        }
    }

    fun resolve(selected: String?, configured: List<ConnectionSource>): String =
        if (selected == ConnectionSource.TIF.backend) ConnectionSource.TIF.backend else configured.firstOrNull { it.backend == selected }?.backend
            ?: configured.firstOrNull()?.backend ?: selected ?: "KONOMITV"

    /**
     * Normalizes a user-entered Jellyfin server URL (e.g. "https://jf.example.com/" or
     * "192.168.1.10:8096") into a canonical base URL without trailing slash.
     * Returns an empty string if the input is blank or invalid.
     */
    fun normalizeJellyfinUrl(rawUrl: String): String {
        val trimmed = rawUrl.trim().trimEnd('/')
        if (trimmed.isEmpty() || trimmed.any(Char::isWhitespace)) return ""
        val withScheme = when {
            trimmed.startsWith("http://", ignoreCase = true) -> "http://" + trimmed.substring(7)
            trimmed.startsWith("https://", ignoreCase = true) -> "https://" + trimmed.substring(8)
            trimmed.matches(Regex("""^(\d{1,3}\.){3}\d{1,3}(:\d+)?(/.*)?$""")) ||
                trimmed.startsWith("localhost", ignoreCase = true) ||
                trimmed.contains(":8096") -> "http://$trimmed"
            else -> "https://$trimmed"
        }
        val parsed = withScheme.toHttpUrlOrNull() ?: return ""
        if (parsed.scheme !in listOf("http", "https") || parsed.host.isBlank()) return ""
        return parsed.toString().trimEnd('/')
    }

    /** Extracts a concise host (with non-default port) label for UI status display. */
    fun jellyfinHostLabel(url: String): String {
        val parsed = normalizeJellyfinUrl(url).toHttpUrlOrNull() ?: return url.trim()
        val defaultPort = if (parsed.scheme == "https") 443 else 80
        return if (parsed.port != defaultPort) "${parsed.host}:${parsed.port}" else parsed.host
    }

    /** Formats a configured source's host/port (and optional username) for UI status display. */
    fun sourceEndpointLabel(host: String, port: String, username: String? = null): String {
        val trimmedHost = host.trim()
        if (trimmedHost.isEmpty() || trimmedHost == KONOMI_PLACEHOLDER) return ""
        val hostPart = trimmedHost.toHttpUrlOrNull()?.host ?: trimmedHost
        if (!moe.huggy.honorebi.data.honolink.HonoLinkPlugin.installed.value && hostPart.endsWith(".honolink.invalid")) return ""
        val trimmedPort = port.trim()
        val endpoint = when {
            hostPart.endsWith(".honolink.invalid", ignoreCase = true) -> "HonoLink"
            trimmedPort.isNotBlank() -> "$hostPart:$trimmedPort"
            else -> hostPart
        }
        val cleanUser = username?.trim().orEmpty()
        return if (cleanUser.isNotBlank()) "$cleanUser @ $endpoint" else endpoint
    }
}

internal fun Preferences.configuredConnectionSources(): List<ConnectionSource> =
    ConnectionSourcePolicy.configured(
        this[SettingsRepository.KONOMI_IP].orEmpty(), this[SettingsRepository.KONOMI_PORT] ?: "7000",
        this[SettingsRepository.EDCB_IP].orEmpty(), this[SettingsRepository.EDCB_PORT] ?: "4510",
        this[SettingsRepository.EPGSTATION_IP].orEmpty(), this[SettingsRepository.EPGSTATION_PORT] ?: "8888",
        this[SettingsRepository.MIRAKURUN_IP].orEmpty(), this[SettingsRepository.MIRAKURUN_PORT] ?: "40772",
    )

internal fun Preferences.resolvedBackendType(): String =
    ConnectionSourcePolicy.resolve(this[SettingsRepository.BACKEND_TYPE], configuredConnectionSources())

@androidx.annotation.Keep
data class ConnectionSourceSettings(
    val id: String,
    val label: String = "",
    val host: String,
    val port: String,
    val httpPort: String? = null,
)

@androidx.annotation.Keep
data class ConnectionSettingsSnapshot(
    val sources: List<ConnectionSourceSettings>,
    val mainSystem: String,
    val preferredSource: String = "KONOMITV",
    val edcbRecordPlayMethod: String = "DIRECT",
    val headerProfiles: ConnectionHeaderProfiles = ConnectionHeaderProfiles(),
    val smbServers: List<ConnectionSmbSettings> = emptyList(),
    val jellyfin: ConnectionJellyfinSettings = ConnectionJellyfinSettings(),
    val account: ConnectionAccountSettings? = null,
    val trustLocalSelfSignedCerts: Boolean = false,
)

internal fun ConnectionSettingsSnapshot.recordCacheIdentity(): String? =
    if (mainSystem == "TIF") null
    else mainSystem + ":" + SharedGson.instance.toJson(sources.firstOrNull { it.id == mainSystem })

@androidx.annotation.Keep
data class ConnectionHeader(val name: String, val value: String? = null, val valueConfigured: Boolean = false)
@androidx.annotation.Keep
data class ConnectionHeaderProfile(val id: String, val name: String, val headers: List<ConnectionHeader>)
@androidx.annotation.Keep
data class ConnectionHeaderProfiles(
    val profiles: List<ConnectionHeaderProfile> = emptyList(),
    val assignments: Map<String, String> = emptyMap(),
)

internal fun HeaderProfileSettings.toConnectionHeaderProfiles(): ConnectionHeaderProfiles = ConnectionHeaderProfiles(
    profiles = profiles.map { profile -> ConnectionHeaderProfile(profile.id, profile.name,
        profile.headers.map { ConnectionHeader(it.name, valueConfigured = true) }) },
    assignments = assignments,
)
@androidx.annotation.Keep
data class ConnectionSmbSettings(
    val id: String,
    val name: String,
    val ip: String,
    val port: String = "445",
    val user: String = "",
    val password: String? = null,
    val passwordConfigured: Boolean = false,
    val isShared: Boolean? = null,
    val ownerProfileId: String? = null,
)
@androidx.annotation.Keep
data class ConnectionJellyfinSettings(
    val enabled: Boolean = false,
    val url: String = "",
    val username: String = "",
    val password: String? = null,
    val apiToken: String? = null,
    val tokenConfigured: Boolean = false,
)
@androidx.annotation.Keep
data class ConnectionAccountSettings(val userName: String? = null)

internal fun Preferences.activeProfileId(): String =
    this[SettingsRepository.ACTIVE_PROFILE_ID]?.takeIf { it.isNotBlank() }
        ?: com.beeregg2001.komorebi.data.profile.DEFAULT_OWNER_PROFILE_ID

internal fun Preferences.activeProfileIsOwner(): Boolean =
    this[SettingsRepository.ACTIVE_PROFILE_IS_OWNER] ?: true

internal fun Preferences.storedSmbServers(): List<com.beeregg2001.komorebi.data.smb.SmbServer> =
    SharedGson.instance.fromJson(this[SettingsRepository.SMB_SERVER_LIST] ?: "[]",
        object : com.google.gson.reflect.TypeToken<List<com.beeregg2001.komorebi.data.smb.SmbServer>>() {}.type)
        ?: emptyList()

internal fun Preferences.visibleSmbServers(): List<com.beeregg2001.komorebi.data.smb.SmbServer> {
    val profileId = activeProfileId()
    return storedSmbServers().filter { it.isVisibleTo(profileId) }
}

internal fun Preferences.connectionSettingsSnapshot(headerProfiles: HeaderProfileSettings = HeaderProfileSettings()): ConnectionSettingsSnapshot = ConnectionSettingsSnapshot(
    sources = listOf(
        ConnectionSourceSettings("KONOMITV", "KonomiTV",
            this[SettingsRepository.KONOMI_IP].orEmpty().takeUnless { it == ConnectionSourcePolicy.KONOMI_PLACEHOLDER }.orEmpty(),
            this[SettingsRepository.KONOMI_PORT] ?: "7000"),
        ConnectionSourceSettings("EDCB", "EDCB", this[SettingsRepository.EDCB_IP].orEmpty(),
            this[SettingsRepository.EDCB_PORT] ?: "4510", this[SettingsRepository.EDCB_HTTP_PORT] ?: "5510"),
        ConnectionSourceSettings("EPGSTATION", "EPGStation", this[SettingsRepository.EPGSTATION_IP].orEmpty(),
            this[SettingsRepository.EPGSTATION_PORT] ?: "8888"),
        ConnectionSourceSettings("MIRAKURUN_ONLY", "Mirakurun", this[SettingsRepository.MIRAKURUN_IP].orEmpty(),
            this[SettingsRepository.MIRAKURUN_PORT] ?: "40772"),
    ), mainSystem = resolvedBackendType(),
    preferredSource = this[SettingsRepository.PREFERRED_STREAM_SOURCE] ?: "KONOMITV",
    edcbRecordPlayMethod = this[SettingsRepository.EDCB_RECORD_PLAY_METHOD] ?: "DIRECT",
    headerProfiles = headerProfiles.toConnectionHeaderProfiles(),
    smbServers = visibleSmbServers().map {
        ConnectionSmbSettings(
            id = it.id,
            name = it.name,
            ip = it.ip,
            port = it.port,
            user = it.user,
            passwordConfigured = it.password.isNotEmpty(),
            isShared = it.isShared,
            ownerProfileId = it.ownerProfileId,
        )
    },
    jellyfin = ConnectionJellyfinSettings(
        enabled = this[SettingsRepository.JELLYFIN_ENABLED] ?: false,
        url = ConnectionSourcePolicy.normalizeJellyfinUrl(this[SettingsRepository.JELLYFIN_URL].orEmpty()),
        username = this[SettingsRepository.JELLYFIN_USERNAME].orEmpty(),
        tokenConfigured = !this[SettingsRepository.JELLYFIN_ACCESS_TOKEN].isNullOrBlank(),
    ),
    trustLocalSelfSignedCerts = this[SettingsRepository.TRUST_LOCAL_SELF_SIGNED_CERTS] ?: false,
)
