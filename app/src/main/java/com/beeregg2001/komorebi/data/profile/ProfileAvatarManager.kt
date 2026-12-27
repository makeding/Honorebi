package com.beeregg2001.komorebi.data.profile

import android.content.Context
import com.beeregg2001.komorebi.common.UrlBuilder
import com.beeregg2001.komorebi.data.ConnectionSourcePolicy
import com.beeregg2001.komorebi.data.api.interceptor.CloudflareAccessConfiguration
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinAuthHeader
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinServerConfig
import com.beeregg2001.komorebi.data.network.HeaderProfileBackend
import com.beeregg2001.komorebi.data.network.HeaderProfileBackends
import com.beeregg2001.komorebi.data.network.HeaderProfileConfiguration
import com.beeregg2001.komorebi.data.network.HeaderProfileSettings
import com.beeregg2001.komorebi.data.network.HeaderProfileTarget
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Named
import javax.inject.Singleton

data class ProfileAvatarPresetColor(
    val id: String,
    val colorHex: Long,
)

@Singleton
class ProfileAvatarManager @Inject constructor(
    @ApplicationContext context: Context,
    @Named("access") private val okHttpClient: OkHttpClient,
) {
    private val avatarDir = File(context.filesDir, "profile_avatars")

    data class AvatarSyncResult(
        val updated: Boolean,
        val resolvedSource: String?,
        val updatedAtMs: Long,
    )

    fun avatarFile(profileId: String): File {
        val safeId = profileId.replace(Regex("[^A-Za-z0-9_-]"), "_").ifBlank { DEFAULT_OWNER_PROFILE_ID }
        return File(avatarDir, "$safeId.png")
    }

    fun hasCachedAvatar(profileId: String): Boolean =
        avatarFile(profileId).let { it.exists() && it.length() > 0L }

    fun deleteAvatar(profileId: String) {
        val file = avatarFile(profileId)
        val tmp = File(avatarDir, "${file.name}.tmp")
        runCatching { tmp.delete() }
        runCatching { file.delete() }
    }

    fun clearAllAvatars() {
        runCatching {
            if (avatarDir.exists()) {
                avatarDir.listFiles()?.forEach { it.delete() }
            }
        }
    }

    fun purgeIfKonomiDefaultAvatar(profileId: String): Boolean {
        val file = avatarFile(profileId)
        if (!isKonomiDefaultAvatarFile(file)) return false
        deleteAvatar(profileId)
        return true
    }

    suspend fun syncRemoteAvatar(
        profile: UserProfile,
        sharedKonomiIp: String,
        sharedKonomiPort: String,
        sharedJellyfinUrl: String,
        headerProfiles: HeaderProfileSettings,
        forceRefresh: Boolean = false,
    ): AvatarSyncResult = withContext(Dispatchers.IO) {
        if (profile.avatar.source == ProfileAvatarSource.PRESET) {
            return@withContext AvatarSyncResult(
                updated = false,
                resolvedSource = "PRESET",
                updatedAtMs = profile.avatar.cachedUpdatedAtMs,
            )
        }

        if (!forceRefresh) {
            purgeIfKonomiDefaultAvatar(profile.id)
            if (hasCachedAvatar(profile.id)) {
                return@withContext AvatarSyncResult(
                    updated = false,
                    resolvedSource = profile.avatar.cachedRemoteSource,
                    updatedAtMs = profile.avatar.cachedUpdatedAtMs,
                )
            }
            if (profile.avatar.cachedRemoteSource == AVATAR_CACHE_NONE &&
                profile.avatar.cachedUpdatedAtMs > 0L
            ) {
                return@withContext AvatarSyncResult(
                    updated = false,
                    resolvedSource = AVATAR_CACHE_NONE,
                    updatedAtMs = profile.avatar.cachedUpdatedAtMs,
                )
            }
        }

        val downloaded = when (profile.avatar.source) {
            ProfileAvatarSource.PRESET -> null
            ProfileAvatarSource.HONOMI -> tryDownloadHonomiAvatar(
                profile = profile,
                sharedKonomiIp = sharedKonomiIp,
                sharedKonomiPort = sharedKonomiPort,
                headerProfiles = headerProfiles,
            )
            ProfileAvatarSource.JELLYFIN -> tryDownloadJellyfinAvatar(
                profile = profile,
                sharedJellyfinUrl = sharedJellyfinUrl,
                headerProfiles = headerProfiles,
            )
            ProfileAvatarSource.AUTO -> tryDownloadHonomiAvatar(
                profile = profile,
                sharedKonomiIp = sharedKonomiIp,
                sharedKonomiPort = sharedKonomiPort,
                headerProfiles = headerProfiles,
            ) ?: tryDownloadJellyfinAvatar(
                profile = profile,
                sharedJellyfinUrl = sharedJellyfinUrl,
                headerProfiles = headerProfiles,
            )
        }

        downloaded ?: AvatarSyncResult(
            updated = true,
            resolvedSource = AVATAR_CACHE_NONE,
            updatedAtMs = System.currentTimeMillis(),
        )
    }

    private fun tryDownloadHonomiAvatar(
        profile: UserProfile,
        sharedKonomiIp: String,
        sharedKonomiPort: String,
        headerProfiles: HeaderProfileSettings,
    ): AvatarSyncResult? {
        val session = profile.honomiAccount.session ?: return null
        if (session.token.isBlank()) return null

        val (resolvedIp, resolvedPort) = profile.honomiAccount.resolveEndpoint(sharedKonomiIp, sharedKonomiPort)
        val baseUrl = session.origin.takeIf { it.isNotBlank() }
            ?: if (resolvedIp.isNotBlank() && resolvedIp != ConnectionSourcePolicy.KONOMI_PLACEHOLDER) {
                UrlBuilder.formatBaseUrl(resolvedIp, resolvedPort, "https")
            } else {
                ""
            }
        val parsedBase = baseUrl.toHttpUrlOrNull() ?: return null
        val iconUrl = parsedBase.newBuilder()
            .encodedPath("/api/users/me/icon")
            .query(null)
            .fragment(null)
            .build()

        val assignedHeaderProfileId = profile.honomiAccount.resolveHeaderProfileId(
            headerProfiles.assignments[HeaderProfileBackends.KONOMITV],
        )
        val accessConfig = buildScopedAccessConfig(
            backend = HeaderProfileBackends.KONOMITV,
            baseUrl = "${parsedBase.scheme}://${parsedBase.host}:${parsedBase.port}",
            assignedProfileId = assignedHeaderProfileId,
            headerProfiles = headerProfiles,
        )
        val resolvedHeaders = accessConfig.headerProfiles?.headersFor(
            HeaderProfileBackends.KONOMITV,
            iconUrl.toString(),
        ).orEmpty()

        val request = Request.Builder()
            .url(iconUrl)
            .tag(HeaderProfileBackend::class.java, HeaderProfileBackend(HeaderProfileBackends.KONOMITV))
            .tag(CloudflareAccessConfiguration::class.java, accessConfig)
            .header("Authorization", "Bearer ${session.token}")
            .apply {
                resolvedHeaders.forEach { (name, value) -> header(name, value) }
            }
            .get()
            .build()

        return downloadAndStoreImage(profile.id, request, "HONOMI")
    }

    private fun tryDownloadJellyfinAvatar(
        profile: UserProfile,
        sharedJellyfinUrl: String,
        headerProfiles: HeaderProfileSettings,
    ): AvatarSyncResult? {
        val jf = profile.jellyfinAccount
        if (!jf.isConfigured || jf.userId.isBlank()) return null

        val resolvedUrl = ConnectionSourcePolicy.normalizeJellyfinUrl(jf.resolveUrl(sharedJellyfinUrl))
        val parsedBase = resolvedUrl.toHttpUrlOrNull() ?: return null
        val avatarUrl = parsedBase.newBuilder()
            .addPathSegments("Users")
            .addPathSegment(jf.userId)
            .addPathSegments("Images/Primary")
            .addQueryParameter("maxWidth", "256")
            .addQueryParameter("quality", "90")
            .build()

        val assignedHeaderProfileId = jf.resolveHeaderProfileId(
            headerProfiles.assignments[HeaderProfileBackends.JELLYFIN],
        )
        val accessConfig = buildScopedAccessConfig(
            backend = HeaderProfileBackends.JELLYFIN,
            baseUrl = resolvedUrl,
            assignedProfileId = assignedHeaderProfileId,
            headerProfiles = headerProfiles,
        )
        val resolvedHeaders = accessConfig.headerProfiles?.headersFor(
            HeaderProfileBackends.JELLYFIN,
            avatarUrl.toString(),
        ).orEmpty()

        val authHeader = JellyfinAuthHeader.build(
            JellyfinServerConfig(
                url = resolvedUrl,
                userId = jf.userId,
                accessToken = jf.accessToken,
                deviceId = jf.deviceId.ifBlank { "komorebi-avatar" },
                enabled = true,
            ),
        )
        val request = Request.Builder()
            .url(avatarUrl)
            .tag(HeaderProfileBackend::class.java, HeaderProfileBackend(HeaderProfileBackends.JELLYFIN))
            .tag(CloudflareAccessConfiguration::class.java, accessConfig)
            .header(JellyfinAuthHeader.HEADER_NAME, authHeader)
            .apply {
                resolvedHeaders.forEach { (name, value) -> header(name, value) }
            }
            .get()
            .build()

        return downloadAndStoreImage(profile.id, request, "JELLYFIN")
    }

    private fun buildScopedAccessConfig(
        backend: String,
        baseUrl: String,
        assignedProfileId: String?,
        headerProfiles: HeaderProfileSettings,
    ): CloudflareAccessConfiguration {
        val scopedAssignments = if (assignedProfileId != null &&
            headerProfiles.profiles.any { it.id == assignedProfileId }
        ) {
            mapOf(backend to assignedProfileId)
        } else {
            emptyMap()
        }
        val scopedSettings = headerProfiles.copy(assignments = scopedAssignments)
        return CloudflareAccessConfiguration(
            backendBaseUrl = baseUrl,
            headerProfiles = HeaderProfileConfiguration(
                settings = scopedSettings,
                targets = listOf(HeaderProfileTarget(backend, baseUrl)),
            ),
        )
    }

    private fun downloadAndStoreImage(
        profileId: String,
        request: Request,
        sourceName: String,
    ): AvatarSyncResult? = runCatching {
        okHttpClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) return@runCatching null
            val contentType = response.header("Content-Type").orEmpty().lowercase()
            if (contentType.isNotBlank() && !contentType.startsWith("image/")) {
                return@runCatching null
            }
            val bytes = response.body.bytes()
            if (bytes.isEmpty()) return@runCatching null
            if (sourceName == "HONOMI" && isKonomiDefaultAvatar(bytes)) {
                purgeIfKonomiDefaultAvatar(profileId)
                return@runCatching null
            }
            if (!avatarDir.exists()) {
                avatarDir.mkdirs()
            }
            val target = avatarFile(profileId)
            val tmp = File(avatarDir, "${target.name}.tmp")
            tmp.outputStream().use { out ->
                out.write(bytes)
                out.flush()
            }
            if (!tmp.renameTo(target)) {
                tmp.copyTo(target, overwrite = true)
                tmp.delete()
            }
            AvatarSyncResult(
                updated = true,
                resolvedSource = sourceName,
                updatedAtMs = System.currentTimeMillis(),
            )
        }
    }.getOrNull()

    companion object {
        const val AVATAR_CACHE_NONE = "NONE"

        // KonomiTV / HonomiTV server/static/account-icons/default.png (25,221 bytes)
        const val KONOMI_DEFAULT_AVATAR_SIZE_BYTES = 25_221L
        const val KONOMI_DEFAULT_AVATAR_SHA256 =
            "d3e4f5f67c8941930bc0daad76ae85bcb97970d9f8f37fbc87943d3aa7bb1dc8"

        fun isKonomiDefaultAvatar(bytes: ByteArray): Boolean {
            if (bytes.size.toLong() != KONOMI_DEFAULT_AVATAR_SIZE_BYTES) return false
            val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
            val hex = buildString(digest.size * 2) {
                for (b in digest) {
                    append(((b.toInt() ushr 4) and 0xF).toString(16))
                    append((b.toInt() and 0xF).toString(16))
                }
            }
            return hex == KONOMI_DEFAULT_AVATAR_SHA256
        }

        fun isKonomiDefaultAvatarFile(file: File): Boolean = runCatching {
            file.exists() &&
                file.length() == KONOMI_DEFAULT_AVATAR_SIZE_BYTES &&
                isKonomiDefaultAvatar(file.readBytes())
        }.getOrDefault(false)

        val presetColors: List<ProfileAvatarPresetColor> = listOf(
            ProfileAvatarPresetColor("indigo", 0xFF4F5D95),
            ProfileAvatarPresetColor("slate", 0xFF4A6074),
            ProfileAvatarPresetColor("teal", 0xFF2D7A78),
            ProfileAvatarPresetColor("sage", 0xFF4E7A5B),
            ProfileAvatarPresetColor("amber", 0xFF9C7233),
            ProfileAvatarPresetColor("terracotta", 0xFFA35344),
            ProfileAvatarPresetColor("plum", 0xFF7B4E7D),
            ProfileAvatarPresetColor("charcoal", 0xFF4B5058),
        )

        val presetIconIds: List<String> = listOf(
            "initial",
            "tv",
            "film",
            "music",
            "star",
            "cat",
            "leaf",
            "coffee",
        )

        fun resolvePresetColor(id: String): ProfileAvatarPresetColor =
            presetColors.firstOrNull { it.id == id } ?: presetColors.first()
    }
}
