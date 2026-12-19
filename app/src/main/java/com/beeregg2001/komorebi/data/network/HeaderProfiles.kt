package com.beeregg2001.komorebi.data.network

import androidx.annotation.Keep
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/** A named set of request-header overrides, shared by any number of backends. */
@Keep
data class HeaderProfile(
    val id: String,
    val name: String,
    val headers: List<HeaderOverride>,
    val migratedCloudflareScope: Boolean = false,
) {
    override fun toString(): String = "HeaderProfile(id=$id, name=$name, headers=${headers.map { it.name }})"
}

@Keep
data class HeaderOverride(val name: String, val value: String) {
    override fun toString(): String = "HeaderOverride(name=$name)"
}

@Keep
data class HeaderProfileSettings(
    val profiles: List<HeaderProfile> = emptyList(),
    /** Backend identifier to profile ID; absent means no overrides. */
    val assignments: Map<String, String> = emptyMap(),
)

/** HTTP backends use stable IDs, independent of the main-system selection. */
object HeaderProfileBackends {
    const val KONOMITV = "KONOMITV"
    const val EDCB = "EDCB"
    const val MIRAKURUN = "MIRAKURUN_ONLY"
    const val EPGSTATION = "EPGSTATION"
    const val JELLYFIN = "JELLYFIN"
    val all = listOf(KONOMITV, EDCB, MIRAKURUN, EPGSTATION, JELLYFIN)
}

/** Moves the previously configured Cloudflare token into an ordinary profile. */
fun legacyCloudflareProfile(clientId: String, clientSecret: String): HeaderProfileSettings {
    if (clientId.isBlank() || clientSecret.isBlank()) return HeaderProfileSettings()
    val id = "cloudflare-access"
    return HeaderProfileSettings(
        profiles = listOf(HeaderProfile(id, "Cloudflare Access", listOf(
            HeaderOverride("CF-Access-Client-Id", clientId),
            HeaderOverride("CF-Access-Client-Secret", clientSecret),
        ), migratedCloudflareScope = true)),
        assignments = HeaderProfileBackends.all.associateWith { id },
    )
}

data class HeaderProfileTarget(val backend: String, val baseUrl: String)
data class HeaderProfileBackend(val id: String)

/** Resolves overrides only for an explicitly assigned backend origin. */
data class HeaderProfileConfiguration(
    val settings: HeaderProfileSettings,
    val targets: List<HeaderProfileTarget>,
) {
    private val headersByBackend = targets.mapNotNull { target ->
        val url = target.baseUrl.toHttpUrlOrNull() ?: return@mapNotNull null
        val id = settings.assignments[target.backend]
        val profile = settings.profiles.firstOrNull { it.id == id }
        target.backend to Target(Origin(url.scheme, url.host, url.port), url.encodedPath.trimEnd('/'),
            profile?.headers.orEmpty().associate { it.name to it.value }, profile?.migratedCloudflareScope == true)
    }.toMap()

    val headerNames: Set<String> = headersByBackend.values.flatMap { it.headers.keys }.toSet()

    fun headersFor(backend: String, url: String): Map<String, String> {
        val parsed = url.toHttpUrlOrNull() ?: return emptyMap()
        val target = headersByBackend[backend] ?: return emptyMap()
        return if (target.matches(Origin(parsed.scheme, parsed.host, parsed.port))) target.headers else emptyMap()
    }

    fun headersFor(url: String): Map<String, String> {
        val parsed = url.toHttpUrlOrNull() ?: return emptyMap()
        val origin = Origin(parsed.scheme, parsed.host, parsed.port)
        val candidates = headersByBackend.values.filter { it.matches(origin) }
        val pathMatches = candidates.filter { it.basePath.isNotEmpty() &&
            (parsed.encodedPath == it.basePath || parsed.encodedPath.startsWith(it.basePath + "/")) }
        val narrowed = if (pathMatches.isEmpty()) candidates else {
            val longest = pathMatches.maxOf { it.basePath.length }
            pathMatches.filter { it.basePath.length == longest }
        }
        return narrowed.map { it.headers }.distinct().singleOrNull().orEmpty()
    }

    override fun toString(): String = "HeaderProfileConfiguration(targets=$targets, profiles=${settings.profiles})"

    private data class Origin(val scheme: String, val host: String, val port: Int)
    private data class Target(val origin: Origin, val basePath: String, val headers: Map<String, String>, val migratedCloudflareScope: Boolean) {
        fun matches(other: Origin): Boolean = if (migratedCloudflareScope)
            origin.scheme == "https" && other.scheme == "https" && origin.host == other.host
        else origin == other
    }
}
