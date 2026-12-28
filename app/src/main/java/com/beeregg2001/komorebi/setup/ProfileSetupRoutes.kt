package com.beeregg2001.komorebi.setup

import android.content.Context
import androidx.annotation.Keep
import com.beeregg2001.komorebi.R
import com.beeregg2001.komorebi.data.profile.MAX_PROFILES
import com.beeregg2001.komorebi.data.profile.PROFILE_PIN_LENGTH
import com.beeregg2001.komorebi.data.profile.ProfileAvatarConfig
import com.beeregg2001.komorebi.data.profile.ProfileAvatarSource
import com.beeregg2001.komorebi.data.profile.ProfilePinUpdate
import com.beeregg2001.komorebi.data.profile.ProfileRepository
import com.beeregg2001.komorebi.data.profile.ProfileSessionCoordinator
import com.beeregg2001.komorebi.data.profile.ProfileStartupBehavior
import com.beeregg2001.komorebi.data.profile.UserProfile
import com.google.gson.GsonBuilder
import io.ktor.http.ContentType
import io.ktor.server.application.call
import io.ktor.server.request.receiveText
import io.ktor.server.response.respondText
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import io.ktor.server.routing.post

@Keep
data class SetupProfileDto(
    val id: String,
    val name: String,
    val isOwner: Boolean,
    val hasPin: Boolean,
    val presetColorId: String,
    val presetIconId: String,
    val avatarSource: String,
    val honomiUserName: String?,
    val honomiUseSharedServer: Boolean,
    val honomiCustomIp: String,
    val honomiCustomPort: String,
    val jellyfinUserName: String?,
    val jellyfinUseSharedServer: Boolean,
    val jellyfinCustomUrl: String,
)

@Keep
data class SetupProfilesSnapshot(
    val profiles: List<SetupProfileDto>,
    val activeProfileId: String,
    val isGuestActive: Boolean,
    val startupBehavior: String,
    val allowAddProfileOnPicker: Boolean = true,
    val allowGuestMode: Boolean = true,
    val maxProfiles: Int = MAX_PROFILES,
)

@Keep
data class PickerOptionsSetupRequest(
    val allowAddProfileOnPicker: Boolean? = null,
    val allowGuestMode: Boolean? = null,
)

@Keep
data class CreateProfileSetupRequest(
    val name: String = "",
    val presetColorId: String? = null,
    val presetIconId: String? = null,
    val rawPin: String? = null,
)

@Keep
data class UpdateProfileSetupRequest(
    val name: String? = null,
    val presetColorId: String? = null,
    val presetIconId: String? = null,
    val avatarSource: String? = null,
    val pinAction: String? = null,
    val rawPin: String? = null,
    val honomiUseSharedServer: Boolean? = null,
    val honomiCustomIp: String? = null,
    val honomiCustomPort: String? = null,
    val jellyfinUseSharedServer: Boolean? = null,
    val jellyfinCustomUrl: String? = null,
)

@Keep
data class StartupBehaviorSetupRequest(
    val startupBehavior: String = "",
)

private fun UserProfile.toSetupDto(): SetupProfileDto = SetupProfileDto(
    id = id,
    name = name,
    isOwner = isOwner,
    hasPin = hasPin,
    presetColorId = avatar.presetColorId,
    presetIconId = avatar.presetIconId,
    avatarSource = avatar.source.name,
    honomiUserName = honomiAccount.session?.userName?.takeIf { it.isNotBlank() },
    honomiUseSharedServer = honomiAccount.useSharedServer,
    honomiCustomIp = honomiAccount.customIp,
    honomiCustomPort = honomiAccount.customPort,
    jellyfinUserName = jellyfinAccount.username.takeIf { jellyfinAccount.isConfigured && it.isNotBlank() },
    jellyfinUseSharedServer = jellyfinAccount.useSharedServer,
    jellyfinCustomUrl = jellyfinAccount.customUrl,
)

private suspend fun buildProfilesSnapshot(profileRepository: ProfileRepository): SetupProfilesSnapshot {
    val registry = profileRepository.ensureInitialized()
    val active = profileRepository.activeProfile.value
    return SetupProfilesSnapshot(
        profiles = registry.profiles.map { it.toSetupDto() },
        activeProfileId = active.id,
        isGuestActive = active.isGuest,
        startupBehavior = registry.startupBehavior.name,
        allowAddProfileOnPicker = registry.isAddProfileOnPickerEnabled,
        allowGuestMode = registry.isGuestModeEnabled,
    )
}

private fun validateRawPin(rawPin: String?): String? {
    val trimmed = rawPin?.trim().orEmpty()
    if (trimmed.isEmpty()) return null
    require(trimmed.length == PROFILE_PIN_LENGTH && trimmed.all(Char::isDigit)) {
        "PIN は $PROFILE_PIN_LENGTH 桁の数字で入力してください。"
    }
    return trimmed
}

fun Route.profileSetupRoutes(
    context: Context,
    session: () -> ConnectionSetupSession?,
    profileRepository: ProfileRepository,
    profileSessionCoordinator: ProfileSessionCoordinator,
    onDataChanged: () -> Unit,
) {
    val gson = GsonBuilder().serializeNulls().create()

    get("/api/profiles") {
        val current = session()
        call.response.headers.append("Cache-Control", "no-store")
        if (current == null) { call.setupExpired(context); return@get }
        try {
            val snapshot = current.authorized(call.request.headers["X-Setup-Token"]) {
                buildProfilesSnapshot(profileRepository)
            }
            call.respondText(gson.toJson(snapshot), ContentType.Application.Json)
        } catch (error: Exception) { call.setupFailure(context, error, code = "PROFILES_LOAD_FAILED") }
    }

    post("/api/profiles") {
        val current = session()
        call.response.headers.append("Cache-Control", "no-store")
        if (current == null) { call.setupExpired(context); return@post }
        try {
            val snapshot = current.authorized(call.request.headers["X-Setup-Token"]) {
                val body = call.receiveText()
                require(body.length <= 8192) { context.getString(R.string.setup_input_too_long) }
                val req = requireNotNull(gson.fromJson(body, CreateProfileSetupRequest::class.java)) {
                    context.getString(R.string.setup_invalid_input)
                }
                val avatar = ProfileAvatarConfig(
                    source = ProfileAvatarSource.AUTO,
                    presetColorId = req.presetColorId?.takeIf { it.isNotBlank() } ?: "indigo",
                    presetIconId = req.presetIconId?.takeIf { it.isNotBlank() } ?: "initial",
                )
                profileRepository.createProfile(
                    name = req.name,
                    avatar = avatar,
                    rawPin = validateRawPin(req.rawPin),
                )
                onDataChanged()
                buildProfilesSnapshot(profileRepository)
            }
            call.respondText(gson.toJson(snapshot), ContentType.Application.Json)
        } catch (error: Exception) { call.setupFailure(context, error, code = "PROFILE_CREATE_FAILED") }
    }

    post("/api/profiles/{id}/update") {
        val current = session()
        call.response.headers.append("Cache-Control", "no-store")
        if (current == null) { call.setupExpired(context); return@post }
        try {
            val profileId = call.parameters["id"].orEmpty()
            require(profileId.isNotBlank()) { context.getString(R.string.setup_invalid_input) }
            val snapshot = current.authorized(call.request.headers["X-Setup-Token"]) {
                val body = call.receiveText()
                require(body.length <= 8192) { context.getString(R.string.setup_input_too_long) }
                val req = requireNotNull(gson.fromJson(body, UpdateProfileSetupRequest::class.java)) {
                    context.getString(R.string.setup_invalid_input)
                }
                val registry = profileRepository.ensureInitialized()
                val existing = registry.findProfile(profileId)
                    ?: throw IllegalArgumentException("プロフィールが見つかりません。")

                val nextAvatar = existing.avatar.copy(
                    source = req.avatarSource?.let { raw ->
                        runCatching { ProfileAvatarSource.valueOf(raw) }.getOrNull()
                    } ?: existing.avatar.source,
                    presetColorId = req.presetColorId?.takeIf { it.isNotBlank() } ?: existing.avatar.presetColorId,
                    presetIconId = req.presetIconId?.takeIf { it.isNotBlank() } ?: existing.avatar.presetIconId,
                )
                val pinUpdate = when (req.pinAction?.lowercase()) {
                    "set" -> {
                        val validPin = validateRawPin(req.rawPin)
                            ?: throw IllegalArgumentException("PIN は $PROFILE_PIN_LENGTH 桁の数字で入力してください。")
                        ProfilePinUpdate.Set(validPin)
                    }
                    "clear" -> ProfilePinUpdate.Clear
                    else -> ProfilePinUpdate.Keep
                }
                profileRepository.updateProfile(
                    profileId = profileId,
                    name = req.name,
                    avatar = nextAvatar,
                    pinUpdate = pinUpdate,
                )
                if (req.honomiUseSharedServer != null) {
                    profileSessionCoordinator.updateHonomiBackendConfig(
                        profileId = profileId,
                        useSharedServer = req.honomiUseSharedServer,
                        customIp = req.honomiCustomIp ?: existing.honomiAccount.customIp,
                        customPort = req.honomiCustomPort ?: existing.honomiAccount.customPort,
                    )
                }
                if (req.jellyfinUseSharedServer != null) {
                    profileSessionCoordinator.updateJellyfinBackendConfig(
                        profileId = profileId,
                        useSharedServer = req.jellyfinUseSharedServer,
                        customUrl = req.jellyfinCustomUrl ?: existing.jellyfinAccount.customUrl,
                    )
                }
                onDataChanged()
                buildProfilesSnapshot(profileRepository)
            }
            call.respondText(gson.toJson(snapshot), ContentType.Application.Json)
        } catch (error: Exception) { call.setupFailure(context, error, code = "PROFILE_UPDATE_FAILED") }
    }

    post("/api/profiles/{id}/delete") {
        val current = session()
        call.response.headers.append("Cache-Control", "no-store")
        if (current == null) { call.setupExpired(context); return@post }
        try {
            val profileId = call.parameters["id"].orEmpty()
            require(profileId.isNotBlank()) { context.getString(R.string.setup_invalid_input) }
            val snapshot = current.authorized(call.request.headers["X-Setup-Token"]) {
                profileSessionCoordinator.deleteProfileCascade(profileId)
                onDataChanged()
                buildProfilesSnapshot(profileRepository)
            }
            call.respondText(gson.toJson(snapshot), ContentType.Application.Json)
        } catch (error: Exception) { call.setupFailure(context, error, code = "PROFILE_DELETE_FAILED") }
    }

    post("/api/profiles/{id}/activate") {
        val current = session()
        call.response.headers.append("Cache-Control", "no-store")
        if (current == null) { call.setupExpired(context); return@post }
        try {
            val profileId = call.parameters["id"].orEmpty()
            require(profileId.isNotBlank()) { context.getString(R.string.setup_invalid_input) }
            val snapshot = current.authorized(call.request.headers["X-Setup-Token"]) {
                profileSessionCoordinator.switchToProfile(profileId)
                onDataChanged()
                buildProfilesSnapshot(profileRepository)
            }
            call.respondText(gson.toJson(snapshot), ContentType.Application.Json)
        } catch (error: Exception) { call.setupFailure(context, error, code = "PROFILE_ACTIVATE_FAILED") }
    }

    post("/api/profiles/guest") {
        val current = session()
        call.response.headers.append("Cache-Control", "no-store")
        if (current == null) { call.setupExpired(context); return@post }
        try {
            val snapshot = current.authorized(call.request.headers["X-Setup-Token"]) {
                profileSessionCoordinator.enterGuestMode()
                onDataChanged()
                buildProfilesSnapshot(profileRepository)
            }
            call.respondText(gson.toJson(snapshot), ContentType.Application.Json)
        } catch (error: Exception) { call.setupFailure(context, error, code = "PROFILE_GUEST_FAILED") }
    }

    post("/api/profiles/startup-behavior") {
        val current = session()
        call.response.headers.append("Cache-Control", "no-store")
        if (current == null) { call.setupExpired(context); return@post }
        try {
            val snapshot = current.authorized(call.request.headers["X-Setup-Token"]) {
                val body = call.receiveText()
                require(body.length <= 4096) { context.getString(R.string.setup_input_too_long) }
                val req = requireNotNull(gson.fromJson(body, StartupBehaviorSetupRequest::class.java)) {
                    context.getString(R.string.setup_invalid_input)
                }
                val behavior = runCatching { ProfileStartupBehavior.valueOf(req.startupBehavior) }.getOrNull()
                    ?: throw IllegalArgumentException("起動時のプロフィール選択設定が不正です。")
                profileRepository.setStartupBehavior(behavior)
                onDataChanged()
                buildProfilesSnapshot(profileRepository)
            }
            call.respondText(gson.toJson(snapshot), ContentType.Application.Json)
        } catch (error: Exception) { call.setupFailure(context, error, code = "PROFILE_STARTUP_FAILED") }
    }

    post("/api/profiles/picker-options") {
        val current = session()
        call.response.headers.append("Cache-Control", "no-store")
        if (current == null) { call.setupExpired(context); return@post }
        try {
            val snapshot = current.authorized(call.request.headers["X-Setup-Token"]) {
                val body = call.receiveText()
                require(body.length <= 4096) { context.getString(R.string.setup_input_too_long) }
                val req = requireNotNull(gson.fromJson(body, PickerOptionsSetupRequest::class.java)) {
                    context.getString(R.string.setup_invalid_input)
                }
                profileRepository.setPickerOptions(
                    allowAddProfileOnPicker = req.allowAddProfileOnPicker,
                    allowGuestMode = req.allowGuestMode,
                )
                onDataChanged()
                buildProfilesSnapshot(profileRepository)
            }
            call.respondText(gson.toJson(snapshot), ContentType.Application.Json)
        } catch (error: Exception) { call.setupFailure(context, error, code = "PROFILE_OPTIONS_FAILED") }
    }
}
