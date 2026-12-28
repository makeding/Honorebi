package com.beeregg2001.komorebi.data.profile

import android.content.Context
import androidx.annotation.Keep
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.beeregg2001.komorebi.data.HomeSectionVisibility
import com.beeregg2001.komorebi.data.auth.HonomiSession

const val DEFAULT_OWNER_PROFILE_ID = "default"
const val GUEST_PROFILE_ID = "guest"
const val MAX_PROFILES = 8
const val PROFILE_PIN_LENGTH = 4

internal val Context.profileDataStore by preferencesDataStore(name = "profiles")
internal val PROFILE_REGISTRY_JSON = stringPreferencesKey("profile_registry_json")

@Keep
enum class ProfileStartupBehavior {
    ASK_WHEN_MULTIPLE,
    AUTO_ENTER_LAST,
}

@Keep
enum class ProfileAvatarSource {
    AUTO,
    HONOMI,
    JELLYFIN,
    PRESET,
}

@Keep
data class ProfileAvatarConfig(
    val source: ProfileAvatarSource = ProfileAvatarSource.AUTO,
    val presetColorId: String = "indigo",
    val presetIconId: String = "initial",
    val cachedRemoteSource: String? = null,
    val cachedUpdatedAtMs: Long = 0L,
)

@Keep
data class ProfilePinConfig(
    val saltBase64: String,
    val hashBase64: String,
    val length: Int = PROFILE_PIN_LENGTH,
    val version: Int = 1,
)

sealed interface ProfilePinUpdate {
    data object Keep : ProfilePinUpdate
    data class Set(val rawPin: String) : ProfilePinUpdate
    data object Clear : ProfilePinUpdate
}

@Keep
data class ProfileHonomiAccount(
    val useSharedServer: Boolean = true,
    val customIp: String = "",
    val customPort: String = "7000",
    val customHeaderProfileId: String? = null,
    val session: HonomiSession? = null,
    val sessionExpired: Boolean = false,
) {
    fun resolveEndpoint(sharedIp: String, sharedPort: String): Pair<String, String> =
        if (useSharedServer) {
            sharedIp to sharedPort.ifBlank { "7000" }
        } else {
            customIp to customPort.ifBlank { "7000" }
        }

    fun resolveHeaderProfileId(sharedAssignment: String?): String? =
        if (useSharedServer) sharedAssignment else customHeaderProfileId?.takeIf { it.isNotBlank() }
}

@Keep
data class ProfileJellyfinAccount(
    val useSharedServer: Boolean = true,
    val customUrl: String = "",
    val customHeaderProfileId: String? = null,
    val enabled: Boolean = false,
    val username: String = "",
    val userId: String = "",
    val accessToken: String = "",
    val deviceId: String = "",
    val sessionExpired: Boolean = false,
) {
    val isConfigured: Boolean
        get() = enabled && accessToken.isNotBlank()

    fun resolveUrl(sharedUrl: String): String =
        if (useSharedServer) sharedUrl else customUrl

    fun resolveHeaderProfileId(sharedAssignment: String?): String? =
        if (useSharedServer) sharedAssignment else customHeaderProfileId?.takeIf { it.isNotBlank() }
}

@Keep
data class ProfileUiPreferences(
    val appTheme: String? = null,
    val startupTab: String? = null,
    val homeSectionVisibility: HomeSectionVisibility? = null,
    val homeQuickShortcutsJson: String? = null,
    val homePickupGenre: String? = null,
    val homePickupTime: String? = null,
    val defaultRecordListView: String? = null,
    val hideAppsTab: Boolean? = null,
)

@Keep
data class UserProfile(
    val id: String,
    val name: String,
    val isOwner: Boolean = false,
    val isGuest: Boolean = false,
    val avatar: ProfileAvatarConfig = ProfileAvatarConfig(),
    val pin: ProfilePinConfig? = null,
    val createdAtMs: Long = System.currentTimeMillis(),
    val lastUsedAtMs: Long = System.currentTimeMillis(),
    val honomiAccount: ProfileHonomiAccount = ProfileHonomiAccount(),
    val jellyfinAccount: ProfileJellyfinAccount = ProfileJellyfinAccount(),
    val preferences: ProfileUiPreferences = ProfileUiPreferences(),
) {
    val hasPin: Boolean
        get() = pin != null
}

fun createGuestProfile(name: String): UserProfile = UserProfile(
    id = GUEST_PROFILE_ID,
    name = name,
    isOwner = false,
    isGuest = true,
    avatar = ProfileAvatarConfig(
        source = ProfileAvatarSource.PRESET,
        presetColorId = "slate",
        presetIconId = "guest",
    ),
    pin = null,
    honomiAccount = ProfileHonomiAccount(useSharedServer = true, session = null),
    jellyfinAccount = ProfileJellyfinAccount(useSharedServer = true, enabled = false),
    preferences = ProfileUiPreferences(),
)

@Keep
data class ProfileRegistry(
    val schemaVersion: Int = 1,
    val profiles: List<UserProfile> = emptyList(),
    val activeProfileId: String? = null,
    val startupBehavior: ProfileStartupBehavior = ProfileStartupBehavior.ASK_WHEN_MULTIPLE,
    val allowAddProfileOnPicker: Boolean? = null,
    val allowGuestMode: Boolean? = null,
    val sharedKonomiIp: String = "",
    val sharedKonomiPort: String = "7000",
    val sharedJellyfinUrl: String = "",
) {
    val isAddProfileOnPickerEnabled: Boolean
        get() = allowAddProfileOnPicker != false

    val isGuestModeEnabled: Boolean
        get() = allowGuestMode != false

    fun findProfile(profileId: String?): UserProfile? =
        if (profileId.isNullOrBlank()) null else profiles.firstOrNull { it.id == profileId }

    fun ownerProfile(): UserProfile? =
        profiles.firstOrNull { it.isOwner }
            ?: findProfile(DEFAULT_OWNER_PROFILE_ID)
            ?: profiles.firstOrNull()

    fun activeOrDefault(): UserProfile? =
        findProfile(activeProfileId) ?: ownerProfile()
}

fun shouldShowStartupGate(registry: ProfileRegistry): Boolean {
    val profiles = registry.profiles
    if (profiles.isEmpty()) return false
    if (profiles.size == 1) {
        return profiles.first().pin != null
    }
    return when (registry.startupBehavior) {
        ProfileStartupBehavior.ASK_WHEN_MULTIPLE -> true
        ProfileStartupBehavior.AUTO_ENTER_LAST -> registry.activeOrDefault()?.pin != null
    }
}
