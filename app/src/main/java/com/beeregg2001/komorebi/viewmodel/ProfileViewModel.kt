package com.beeregg2001.komorebi.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.beeregg2001.komorebi.data.profile.DEFAULT_OWNER_PROFILE_ID
import com.beeregg2001.komorebi.data.profile.ProfileAvatarConfig
import com.beeregg2001.komorebi.data.profile.ProfileAvatarManager
import com.beeregg2001.komorebi.data.profile.ProfilePinUpdate
import com.beeregg2001.komorebi.data.profile.ProfileRegistry
import com.beeregg2001.komorebi.data.profile.ProfileRepository
import com.beeregg2001.komorebi.data.profile.ProfileSessionCoordinator
import com.beeregg2001.komorebi.data.profile.ProfileStartupBehavior
import com.beeregg2001.komorebi.data.profile.ProfileSwitchEvent
import com.beeregg2001.komorebi.data.profile.UserProfile
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class ProfileUiState(
    val profiles: List<UserProfile> = emptyList(),
    val activeProfile: UserProfile = UserProfile(
        id = DEFAULT_OWNER_PROFILE_ID,
        name = "",
        isOwner = true,
    ),
    val registry: ProfileRegistry = ProfileRegistry(),
    val isGateLocked: Boolean = false,
    val ownerProfile: UserProfile? = null,
    val isOwnerElevated: Boolean = false,
    val pinCooldownRemainingSec: Int = 0,
    val isSwitching: Boolean = false,
    val errorMessage: String? = null,
) {
    val canModifyOwnerProtected: Boolean
        get() = activeProfile.isOwner || isOwnerElevated
}

private data class LocalProfileControlState(
    val isOwnerElevated: Boolean = false,
    val pinCooldownRemainingSec: Int = 0,
    val isSwitching: Boolean = false,
    val errorMessage: String? = null,
)

@HiltViewModel
class ProfileViewModel @Inject constructor(
    private val profileRepository: ProfileRepository,
    private val sessionCoordinator: ProfileSessionCoordinator,
    val avatarManager: ProfileAvatarManager,
) : ViewModel() {

    private val _isOwnerElevated = MutableStateFlow(false)
    private val _pinCooldownRemainingSec = MutableStateFlow(0)
    private val _isSwitching = MutableStateFlow(false)
    private val _errorMessage = MutableStateFlow<String?>(null)

    private var consecutivePinFailures = 0
    private var cooldownJob: Job? = null

    val profileSwitchEvents: SharedFlow<ProfileSwitchEvent> = sessionCoordinator.profileSwitchEvents

    val uiState: StateFlow<ProfileUiState> = combine(
        combine(
            profileRepository.registry,
            profileRepository.activeProfile,
            profileRepository.isProfileGateLocked,
        ) { registry, activeProfile, isGateLocked ->
            Triple(registry, activeProfile, isGateLocked)
        },
        combine(
            _isOwnerElevated,
            _pinCooldownRemainingSec,
            _isSwitching,
            _errorMessage,
        ) { isOwnerElevated, cooldownSec, isSwitching, errorMessage ->
            LocalProfileControlState(
                isOwnerElevated = isOwnerElevated,
                pinCooldownRemainingSec = cooldownSec,
                isSwitching = isSwitching,
                errorMessage = errorMessage,
            )
        },
    ) { (registry, activeProfile, isGateLocked), local ->
        ProfileUiState(
            profiles = registry.profiles,
            activeProfile = activeProfile,
            registry = registry,
            isGateLocked = isGateLocked,
            ownerProfile = registry.ownerProfile(),
            isOwnerElevated = local.isOwnerElevated,
            pinCooldownRemainingSec = local.pinCooldownRemainingSec,
            isSwitching = local.isSwitching,
            errorMessage = local.errorMessage,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = ProfileUiState(
            profiles = profileRepository.registry.value.profiles,
            activeProfile = profileRepository.activeProfile.value,
            registry = profileRepository.registry.value,
            isGateLocked = profileRepository.isProfileGateLocked.value,
            ownerProfile = profileRepository.registry.value.ownerProfile(),
        ),
    )

    fun initializeStartupGate(onResult: ((Boolean) -> Unit)? = null) {
        viewModelScope.launch {
            try {
                val locked = sessionCoordinator.initializeOnStartup()
                onResult?.invoke(locked)
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                _errorMessage.value = t.message
                onResult?.invoke(false)
            }
        }
    }

    fun unlockProfile(profileId: String, onComplete: (() -> Unit)? = null) {
        viewModelScope.launch {
            _isSwitching.value = true
            _errorMessage.value = null
            _isOwnerElevated.value = false
            try {
                sessionCoordinator.unlockStartupProfile(profileId)
                onComplete?.invoke()
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                _errorMessage.value = t.message
            } finally {
                _isSwitching.value = false
            }
        }
    }

    fun enterGuestMode(onComplete: (() -> Unit)? = null) {
        viewModelScope.launch {
            _isSwitching.value = true
            _errorMessage.value = null
            _isOwnerElevated.value = false
            try {
                sessionCoordinator.enterGuestMode()
                onComplete?.invoke()
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                _errorMessage.value = t.message
            } finally {
                _isSwitching.value = false
            }
        }
    }

    fun switchProfile(profileId: String, onComplete: ((ProfileSwitchEvent) -> Unit)? = null) {
        viewModelScope.launch {
            _isSwitching.value = true
            _errorMessage.value = null
            _isOwnerElevated.value = false
            try {
                val event = sessionCoordinator.switchToProfile(profileId)
                onComplete?.invoke(event)
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                _errorMessage.value = t.message
            } finally {
                _isSwitching.value = false
            }
        }
    }

    fun verifyPin(profileId: String, rawPin: String): Boolean {
        if (_pinCooldownRemainingSec.value > 0) return false
        val matched = profileRepository.verifyPin(profileId, rawPin)
        recordPinVerificationOutcome(matched)
        return matched
    }

    fun verifyOwnerPinForElevation(rawPin: String): Boolean {
        if (_pinCooldownRemainingSec.value > 0) return false
        val matched = profileRepository.verifyOwnerPin(rawPin)
        recordPinVerificationOutcome(matched)
        if (matched) {
            _isOwnerElevated.value = true
        }
        return matched
    }

    fun clearOwnerElevation() {
        _isOwnerElevated.value = false
    }

    fun canModifyOwnerProtected(): Boolean =
        profileRepository.activeProfile.value.isOwner || _isOwnerElevated.value

    fun clearError() {
        _errorMessage.value = null
    }

    fun createProfile(
        name: String,
        avatar: ProfileAvatarConfig = ProfileAvatarConfig(),
        rawPin: String? = null,
        onCreated: ((UserProfile) -> Unit)? = null,
        onError: ((Throwable) -> Unit)? = null,
    ) {
        viewModelScope.launch {
            _errorMessage.value = null
            try {
                val created = profileRepository.createProfile(name = name, avatar = avatar, rawPin = rawPin)
                onCreated?.invoke(created)
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                _errorMessage.value = t.message
                onError?.invoke(t)
            }
        }
    }

    fun updateProfile(
        profileId: String,
        name: String? = null,
        avatar: ProfileAvatarConfig? = null,
        pinUpdate: ProfilePinUpdate = ProfilePinUpdate.Keep,
        onUpdated: ((UserProfile) -> Unit)? = null,
        onError: ((Throwable) -> Unit)? = null,
    ) {
        viewModelScope.launch {
            _errorMessage.value = null
            try {
                val updated = profileRepository.updateProfile(
                    profileId = profileId,
                    name = name,
                    avatar = avatar,
                    pinUpdate = pinUpdate,
                )
                onUpdated?.invoke(updated)
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                _errorMessage.value = t.message
                onError?.invoke(t)
            }
        }
    }

    fun deleteProfile(
        profileId: String,
        onDeleted: ((UserProfile) -> Unit)? = null,
        onError: ((Throwable) -> Unit)? = null,
    ) {
        viewModelScope.launch {
            _errorMessage.value = null
            try {
                val deleted = sessionCoordinator.deleteProfileCascade(profileId)
                onDeleted?.invoke(deleted)
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                _errorMessage.value = t.message
                onError?.invoke(t)
            }
        }
    }

    fun transferOwnership(
        profileId: String,
        onTransferred: ((UserProfile) -> Unit)? = null,
        onError: ((Throwable) -> Unit)? = null,
    ) {
        viewModelScope.launch {
            _errorMessage.value = null
            try {
                val newOwner = profileRepository.transferOwnership(profileId)
                onTransferred?.invoke(newOwner)
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                _errorMessage.value = t.message
                onError?.invoke(t)
            }
        }
    }

    fun setStartupBehavior(behavior: ProfileStartupBehavior) {
        viewModelScope.launch {
            _errorMessage.value = null
            try {
                profileRepository.setStartupBehavior(behavior)
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                _errorMessage.value = t.message
            }
        }
    }

    fun setAllowAddProfileOnPicker(enabled: Boolean) {
        viewModelScope.launch {
            _errorMessage.value = null
            try {
                profileRepository.setPickerOptions(allowAddProfileOnPicker = enabled)
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                _errorMessage.value = t.message
            }
        }
    }

    fun setAllowGuestMode(enabled: Boolean) {
        viewModelScope.launch {
            _errorMessage.value = null
            try {
                profileRepository.setPickerOptions(allowGuestMode = enabled)
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                _errorMessage.value = t.message
            }
        }
    }

    fun updateHonomiBackendConfig(
        profileId: String,
        useSharedServer: Boolean,
        customIp: String = "",
        customPort: String = "7000",
        customHeaderProfileId: String? = null,
        onUpdated: ((UserProfile, Boolean) -> Unit)? = null,
    ) {
        viewModelScope.launch {
            _errorMessage.value = null
            try {
                val (updated, changed) = sessionCoordinator.updateHonomiBackendConfig(
                    profileId = profileId,
                    useSharedServer = useSharedServer,
                    customIp = customIp,
                    customPort = customPort,
                    customHeaderProfileId = customHeaderProfileId,
                )
                onUpdated?.invoke(updated, changed)
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                _errorMessage.value = t.message
            }
        }
    }

    fun updateJellyfinBackendConfig(
        profileId: String,
        useSharedServer: Boolean,
        customUrl: String = "",
        customHeaderProfileId: String? = null,
        onUpdated: ((UserProfile, Boolean) -> Unit)? = null,
    ) {
        viewModelScope.launch {
            _errorMessage.value = null
            try {
                val (updated, changed) = sessionCoordinator.updateJellyfinBackendConfig(
                    profileId = profileId,
                    useSharedServer = useSharedServer,
                    customUrl = customUrl,
                    customHeaderProfileId = customHeaderProfileId,
                )
                onUpdated?.invoke(updated, changed)
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                _errorMessage.value = t.message
            }
        }
    }

    fun refreshAvatar(
        profileId: String,
        onComplete: ((ProfileAvatarManager.AvatarSyncResult) -> Unit)? = null,
    ) {
        viewModelScope.launch {
            try {
                val result = profileRepository.syncRemoteAvatar(profileId, forceRefresh = true)
                onComplete?.invoke(result)
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                _errorMessage.value = t.message
            }
        }
    }

    fun clearAvatarCache(onComplete: (() -> Unit)? = null) {
        viewModelScope.launch {
            try {
                profileRepository.clearAllAvatarCaches()
                val activeId = profileRepository.activeProfile.value.id
                profileRepository.syncRemoteAvatar(activeId, forceRefresh = true)
                onComplete?.invoke()
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                _errorMessage.value = t.message
            }
        }
    }

    private fun recordPinVerificationOutcome(matched: Boolean) {
        if (matched) {
            consecutivePinFailures = 0
            _errorMessage.value = null
            return
        }
        consecutivePinFailures += 1
        if (consecutivePinFailures >= MAX_CONSECUTIVE_PIN_FAILURES) {
            consecutivePinFailures = 0
            startPinCooldown()
        }
    }

    private fun startPinCooldown() {
        cooldownJob?.cancel()
        _pinCooldownRemainingSec.value = PIN_COOLDOWN_SECONDS
        cooldownJob = viewModelScope.launch {
            for (remaining in (PIN_COOLDOWN_SECONDS - 1) downTo 0) {
                delay(1_000L)
                _pinCooldownRemainingSec.value = remaining
            }
        }
    }

    override fun onCleared() {
        cooldownJob?.cancel()
        super.onCleared()
    }

    companion object {
        const val MAX_CONSECUTIVE_PIN_FAILURES = 5
        const val PIN_COOLDOWN_SECONDS = 15
    }
}
