package com.beeregg2001.komorebi.data.profile

import android.content.Context
import androidx.datastore.preferences.core.edit
import coil.imageLoader
import com.beeregg2001.komorebi.common.UrlBuilder
import com.beeregg2001.komorebi.data.ConnectionSourcePolicy
import com.beeregg2001.komorebi.data.SettingsRepository
import com.beeregg2001.komorebi.data.account.KomorebiAccount
import com.beeregg2001.komorebi.data.auth.HonomiSessionStore
import com.beeregg2001.komorebi.data.network.HeaderProfileSettings
import com.beeregg2001.komorebi.util.SharedGson
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.Locale
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

data class ProfileSwitchResult(
    val previousProfile: UserProfile,
    val targetProfile: UserProfile,
    val konomiEndpointChanged: Boolean,
    val jellyfinEndpointChanged: Boolean,
)

@Singleton
class ProfileRepository @Inject constructor(
    @ApplicationContext context: Context,
    private val settingsRepository: SettingsRepository,
    private val sessionStore: HonomiSessionStore,
    private val avatarManager: ProfileAvatarManager,
) {
    private val context: Context = context.applicationContext ?: context
    private val gson get() = SharedGson.instance
    private val registryMutex = Mutex()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile
    private var isProjecting: Boolean = false

    @Volatile
    private var lastPersistedJson: String? = null

    private val defaultFallbackProfile = UserProfile(
        id = DEFAULT_OWNER_PROFILE_ID,
        name = defaultOwnerName(this.context),
        isOwner = true,
        jellyfinAccount = ProfileJellyfinAccount(deviceId = UUID.randomUUID().toString()),
    )

    private val _registry = MutableStateFlow(
        ProfileRegistry(
            profiles = listOf(defaultFallbackProfile),
            activeProfileId = DEFAULT_OWNER_PROFILE_ID,
        ),
    )
    val registry: StateFlow<ProfileRegistry> = _registry.asStateFlow()

    private val _activeProfile = MutableStateFlow(defaultFallbackProfile)
    val activeProfile: StateFlow<UserProfile> = _activeProfile.asStateFlow()

    private val _activeProfileId = MutableStateFlow(DEFAULT_OWNER_PROFILE_ID)
    val activeProfileId: StateFlow<String> = _activeProfileId.asStateFlow()

    private val _isProfileGateLocked = MutableStateFlow(false)
    val isProfileGateLocked: StateFlow<Boolean> = _isProfileGateLocked.asStateFlow()

    private val _initialized = MutableStateFlow(false)
    val initialized: StateFlow<Boolean> = _initialized.asStateFlow()

    init {
        scope.launch {
            context.profileDataStore.data.collect { prefs ->
                val raw = prefs[PROFILE_REGISTRY_JSON]
                if (raw != null && raw != lastPersistedJson) {
                    val parsed = parseRegistry(raw)
                    if (parsed != null) {
                        registryMutex.withLock {
                            val normalized = normalizeRegistry(parsed)
                            lastPersistedJson = raw
                            publishRegistry(normalized)
                            val active = normalized.activeOrDefault()
                            if (active != null) {
                                sessionStore.setActiveProfileId(active.id)
                            }
                            _initialized.value = true
                        }
                    }
                } else if (raw == null && lastPersistedJson != null) {
                    registryMutex.withLock {
                        lastPersistedJson = null
                        _initialized.value = false
                    }
                }
            }
        }
        scope.launch {
            sessionStore.sessionMutations.collect { mutation ->
                registryMutex.withLock {
                    if (isProjecting) return@withLock
                    handleSessionMutationLocked(mutation)
                }
            }
        }
        scope.launch {
            settingsRepository.settingsMutations.collect { mutation ->
                registryMutex.withLock {
                    if (isProjecting) return@withLock
                    handleSettingsMutationLocked(mutation)
                }
            }
        }
    }

    @androidx.annotation.VisibleForTesting
    internal suspend fun resetForTesting() = registryMutex.withLock {
        lastPersistedJson = null
        _initialized.value = false
        _isProfileGateLocked.value = false
        sessionStore.setActiveProfileId(DEFAULT_OWNER_PROFILE_ID)
        sessionStore.replaceActiveSession(null, DEFAULT_OWNER_PROFILE_ID)
        settingsRepository.clearForTesting()
        publishRegistry(
            ProfileRegistry(
                profiles = listOf(defaultFallbackProfile),
                activeProfileId = DEFAULT_OWNER_PROFILE_ID,
            ),
        )
    }

    suspend fun ensureInitialized(): ProfileRegistry = registryMutex.withLock {
        ensureInitializedLocked()
    }

    fun shouldShowStartupGate(): Boolean =
        com.beeregg2001.komorebi.data.profile.shouldShowStartupGate(_registry.value)

    fun evaluateStartupGate(): Boolean {
        val shouldLock = shouldShowStartupGate()
        _isProfileGateLocked.value = shouldLock
        return shouldLock
    }

    fun setProfileGateLocked(locked: Boolean) {
        _isProfileGateLocked.value = locked
    }

    fun verifyPin(profileId: String, rawPin: String): Boolean {
        val profile = _registry.value.findProfile(profileId) ?: return false
        return ProfilePinHasher.verify(rawPin, profile.pin)
    }

    fun verifyOwnerPin(rawPin: String): Boolean {
        val owner = _registry.value.ownerProfile() ?: return false
        return ProfilePinHasher.verify(rawPin, owner.pin)
    }

    suspend fun createProfile(
        name: String,
        avatar: ProfileAvatarConfig = ProfileAvatarConfig(),
        rawPin: String? = null,
    ): UserProfile = registryMutex.withLock {
        val current = ensureInitializedLocked()
        val trimmedName = name.trim()
        require(trimmedName.isNotBlank()) { "プロフィール名を入力してください。" }
        require(current.profiles.size < MAX_PROFILES) {
            "プロフィールは最大 $MAX_PROFILES 件まで作成できます。"
        }
        val pinConfig = rawPin?.let { ProfilePinHasher.hash(it) }
        val now = System.currentTimeMillis()
        val newProfile = UserProfile(
            id = UUID.randomUUID().toString(),
            name = trimmedName,
            isOwner = false,
            avatar = avatar,
            pin = pinConfig,
            createdAtMs = now,
            lastUsedAtMs = now,
            jellyfinAccount = ProfileJellyfinAccount(
                useSharedServer = true,
                deviceId = UUID.randomUUID().toString(),
            ),
        )
        val updated = current.copy(profiles = current.profiles + newProfile)
        persistRegistryLocked(updated, syncToAccount = true)
        newProfile
    }

    suspend fun updateProfile(
        profileId: String,
        name: String? = null,
        avatar: ProfileAvatarConfig? = null,
        pinUpdate: ProfilePinUpdate = ProfilePinUpdate.Keep,
    ): UserProfile = registryMutex.withLock {
        val current = ensureInitializedLocked()
        val existing = current.findProfile(profileId)
            ?: throw IllegalArgumentException("プロフィールが見つかりません。")
        val updatedName = name?.trim()?.also {
            require(it.isNotBlank()) { "プロフィール名を入力してください。" }
        } ?: existing.name
        val updatedPin = when (pinUpdate) {
            ProfilePinUpdate.Keep -> existing.pin
            ProfilePinUpdate.Clear -> null
            is ProfilePinUpdate.Set -> ProfilePinHasher.hash(pinUpdate.rawPin)
        }
        val nextAvatar = if (avatar != null && avatar.source != existing.avatar.source) {
            avatarManager.deleteAvatar(profileId)
            avatar.copy(cachedRemoteSource = null, cachedUpdatedAtMs = 0L)
        } else {
            avatar ?: existing.avatar
        }
        val updatedProfile = existing.copy(
            name = updatedName,
            avatar = nextAvatar,
            pin = updatedPin,
        )
        val updated = current.copy(
            profiles = current.profiles.map { if (it.id == profileId) updatedProfile else it },
        )
        persistRegistryLocked(updated, syncToAccount = hasAccountPresence(updated))
        updatedProfile
    }

    suspend fun deleteProfile(profileId: String): UserProfile = registryMutex.withLock {
        val current = ensureInitializedLocked()
        val target = current.findProfile(profileId)
            ?: throw IllegalArgumentException("プロフィールが見つかりません。")
        require(current.profiles.size > 1) { "最後のプロフィールは削除できません。" }
        require(!target.isOwner) { "オーナープロフィールは削除できません。" }

        val remaining = current.profiles.filterNot { it.id == profileId }
        val activeChanged = current.activeProfileId == profileId
        val nextActive = if (activeChanged) {
            remaining.firstOrNull { it.isOwner } ?: remaining.first()
        } else {
            current.findProfile(current.activeProfileId)
                ?: remaining.firstOrNull { it.isOwner }
                ?: remaining.first()
        }
        val updated = current.copy(
            profiles = remaining,
            activeProfileId = nextActive.id,
        )

        if (activeChanged) {
            projectActiveProfileLocked(nextActive, updated)
        }
        settingsRepository.deletePrivateSmbServersForProfile(profileId)
        avatarManager.deleteAvatar(profileId)
        sessionStore.clearHistoryOwner(profileId)
        persistRegistryLocked(updated, syncToAccount = hasAccountPresence(updated))
        target
    }

    suspend fun transferOwnership(targetProfileId: String): UserProfile = registryMutex.withLock {
        val current = ensureInitializedLocked()
        require(current.findProfile(targetProfileId) != null) { "プロフィールが見つかりません。" }
        val updatedProfiles = current.profiles.map { it.copy(isOwner = (it.id == targetProfileId)) }
        val updated = current.copy(profiles = updatedProfiles)
        persistRegistryLocked(updated, syncToAccount = hasAccountPresence(updated))
        val active = updated.activeOrDefault()
        if (active != null) {
            settingsRepository.setActiveProfileOwnerFlag(active.isOwner)
        }
        updated.findProfile(targetProfileId)!!
    }

    suspend fun setStartupBehavior(behavior: ProfileStartupBehavior) = registryMutex.withLock {
        val current = ensureInitializedLocked()
        val updated = current.copy(startupBehavior = behavior)
        persistRegistryLocked(updated, syncToAccount = hasAccountPresence(updated))
    }

    suspend fun setPickerOptions(
        allowAddProfileOnPicker: Boolean? = null,
        allowGuestMode: Boolean? = null,
    ) = registryMutex.withLock {
        val current = ensureInitializedLocked()
        val updated = current.copy(
            allowAddProfileOnPicker = allowAddProfileOnPicker ?: current.allowAddProfileOnPicker,
            allowGuestMode = allowGuestMode ?: current.allowGuestMode,
        )
        persistRegistryLocked(updated, syncToAccount = hasAccountPresence(updated))
    }

    fun guestProfile(): UserProfile = createGuestProfile(defaultGuestName(context))

    suspend fun activateGuestProfile(): ProfileSwitchResult = registryMutex.withLock {
        var current = ensureInitializedLocked()
        val wasGuest = _activeProfile.value.isGuest
        if (!wasGuest) {
            current = captureActiveProfileRuntimeLocked(current)
            persistRegistryLocked(current, syncToAccount = hasAccountPresence(current))
        }
        val previous = if (wasGuest) _activeProfile.value else current.activeOrDefault()!!
        val guest = guestProfile()

        val konomiChanged = !endpointsEqual(
            previous.honomiAccount.resolveEndpoint(current.sharedKonomiIp, current.sharedKonomiPort),
            guest.honomiAccount.resolveEndpoint(current.sharedKonomiIp, current.sharedKonomiPort),
        )
        val jellyfinChanged =
            ConnectionSourcePolicy.normalizeJellyfinUrl(guest.jellyfinAccount.resolveUrl(current.sharedJellyfinUrl)) !=
                ConnectionSourcePolicy.normalizeJellyfinUrl(previous.jellyfinAccount.resolveUrl(current.sharedJellyfinUrl))

        projectActiveProfileLocked(guest, current)
        _activeProfile.value = guest
        _activeProfileId.value = GUEST_PROFILE_ID

        ProfileSwitchResult(
            previousProfile = previous,
            targetProfile = guest,
            konomiEndpointChanged = konomiChanged,
            jellyfinEndpointChanged = jellyfinChanged,
        )
    }

    suspend fun activateProfile(profileId: String): ProfileSwitchResult = registryMutex.withLock {
        var current = ensureInitializedLocked()
        val wasGuest = _activeProfile.value.isGuest
        if (!wasGuest) {
            current = captureActiveProfileRuntimeLocked(current)
        }
        val previous = if (wasGuest) _activeProfile.value else current.activeOrDefault()!!
        val target = current.findProfile(profileId)
            ?: throw IllegalArgumentException("プロフィールが見つかりません。")

        val konomiChanged = !endpointsEqual(
            previous.honomiAccount.resolveEndpoint(current.sharedKonomiIp, current.sharedKonomiPort),
            target.honomiAccount.resolveEndpoint(current.sharedKonomiIp, current.sharedKonomiPort),
        )
        val jellyfinChanged =
            ConnectionSourcePolicy.normalizeJellyfinUrl(target.jellyfinAccount.resolveUrl(current.sharedJellyfinUrl)) !=
                ConnectionSourcePolicy.normalizeJellyfinUrl(previous.jellyfinAccount.resolveUrl(current.sharedJellyfinUrl))

        val stampedTarget = target.copy(lastUsedAtMs = System.currentTimeMillis())
        val updated = current.copy(
            profiles = current.profiles.map { if (it.id == stampedTarget.id) stampedTarget else it },
            activeProfileId = stampedTarget.id,
        )

        projectActiveProfileLocked(stampedTarget, updated)
        persistRegistryLocked(updated, syncToAccount = hasAccountPresence(updated), preserveGuestActive = false)

        ProfileSwitchResult(
            previousProfile = previous,
            targetProfile = stampedTarget,
            konomiEndpointChanged = konomiChanged,
            jellyfinEndpointChanged = jellyfinChanged,
        )
    }

    suspend fun updateHonomiBackendConfig(
        profileId: String,
        useSharedServer: Boolean,
        customIp: String = "",
        customPort: String = "7000",
        customHeaderProfileId: String? = null,
    ): Pair<UserProfile, Boolean> = registryMutex.withLock {
        val current = ensureInitializedLocked()
        val existing = current.findProfile(profileId)
            ?: throw IllegalArgumentException("プロフィールが見つかりません。")
        val cleanIp = customIp.trim()
        val cleanPort = customPort.trim().ifBlank { "7000" }
        val cleanHeaderId = if (useSharedServer) null else customHeaderProfileId?.takeIf { it.isNotBlank() }

        val oldEndpoint = existing.honomiAccount.resolveEndpoint(current.sharedKonomiIp, current.sharedKonomiPort)
        val nextAccountDraft = existing.honomiAccount.copy(
            useSharedServer = useSharedServer,
            customIp = if (useSharedServer) existing.honomiAccount.customIp else cleanIp,
            customPort = if (useSharedServer) existing.honomiAccount.customPort else cleanPort,
            customHeaderProfileId = cleanHeaderId,
        )
        val newEndpoint = nextAccountDraft.resolveEndpoint(current.sharedKonomiIp, current.sharedKonomiPort)
        val endpointChanged = !endpointsEqual(oldEndpoint, newEndpoint) &&
            oldEndpoint.first.isNotBlank() &&
            oldEndpoint.first != ConnectionSourcePolicy.KONOMI_PLACEHOLDER

        val nextAccount = if (endpointChanged) {
            sessionStore.clearHistoryOwner(profileId)
            nextAccountDraft.copy(session = null, sessionExpired = false)
        } else {
            nextAccountDraft
        }
        val updatedProfile = existing.copy(honomiAccount = nextAccount)
        val updated = current.copy(
            profiles = current.profiles.map { if (it.id == profileId) updatedProfile else it },
        )
        if (updated.activeOrDefault()?.id == profileId) {
            projectActiveProfileLocked(updatedProfile, updated)
        }
        persistRegistryLocked(updated, syncToAccount = hasAccountPresence(updated))
        updatedProfile to endpointChanged
    }

    suspend fun updateJellyfinBackendConfig(
        profileId: String,
        useSharedServer: Boolean,
        customUrl: String = "",
        customHeaderProfileId: String? = null,
    ): Pair<UserProfile, Boolean> = registryMutex.withLock {
        val current = ensureInitializedLocked()
        val existing = current.findProfile(profileId)
            ?: throw IllegalArgumentException("プロフィールが見つかりません。")
        val normalizedCustomUrl = if (useSharedServer) {
            existing.jellyfinAccount.customUrl
        } else {
            ConnectionSourcePolicy.normalizeJellyfinUrl(customUrl)
        }
        val cleanHeaderId = if (useSharedServer) null else customHeaderProfileId?.takeIf { it.isNotBlank() }

        val oldUrl = ConnectionSourcePolicy.normalizeJellyfinUrl(
            existing.jellyfinAccount.resolveUrl(current.sharedJellyfinUrl),
        )
        val nextAccountDraft = existing.jellyfinAccount.copy(
            useSharedServer = useSharedServer,
            customUrl = normalizedCustomUrl,
            customHeaderProfileId = cleanHeaderId,
        )
        val newUrl = ConnectionSourcePolicy.normalizeJellyfinUrl(
            nextAccountDraft.resolveUrl(current.sharedJellyfinUrl),
        )
        val urlChanged = oldUrl != newUrl && oldUrl.isNotBlank()
        val nextAccount = if (urlChanged) {
            nextAccountDraft.copy(
                enabled = false,
                username = "",
                userId = "",
                accessToken = "",
                sessionExpired = false,
            )
        } else {
            nextAccountDraft
        }
        val updatedProfile = existing.copy(jellyfinAccount = nextAccount)
        val updated = current.copy(
            profiles = current.profiles.map { if (it.id == profileId) updatedProfile else it },
        )
        if (updated.activeOrDefault()?.id == profileId) {
            projectActiveProfileLocked(updatedProfile, updated)
        }
        persistRegistryLocked(updated, syncToAccount = hasAccountPresence(updated))
        updatedProfile to urlChanged
    }

    suspend fun updateSharedKonomiServer(ip: String, port: String) = registryMutex.withLock {
        val current = ensureInitializedLocked()
        val cleanIp = ip.trim().takeUnless { it == ConnectionSourcePolicy.KONOMI_PLACEHOLDER }.orEmpty()
        val cleanPort = port.trim().ifBlank { "7000" }
        val oldUrl = formatKonomiOrigin(current.sharedKonomiIp, current.sharedKonomiPort)
        val newUrl = formatKonomiOrigin(cleanIp, cleanPort)
        val changed = oldUrl != newUrl && oldUrl.isNotBlank()

        val updatedProfiles = if (changed) {
            current.profiles.map { profile ->
                if (profile.honomiAccount.useSharedServer) {
                    sessionStore.clearHistoryOwner(profile.id)
                    profile.copy(
                        honomiAccount = profile.honomiAccount.copy(session = null, sessionExpired = false),
                    )
                } else {
                    profile
                }
            }
        } else {
            current.profiles
        }
        val updated = current.copy(
            profiles = updatedProfiles,
            sharedKonomiIp = cleanIp,
            sharedKonomiPort = cleanPort,
        )
        val active = updated.activeOrDefault()
        if (active != null && active.honomiAccount.useSharedServer) {
            projectActiveProfileLocked(active, updated)
        }
        persistRegistryLocked(updated, syncToAccount = hasAccountPresence(updated))
    }

    suspend fun updateSharedJellyfinUrl(rawUrl: String) = registryMutex.withLock {
        val current = ensureInitializedLocked()
        val normalized = ConnectionSourcePolicy.normalizeJellyfinUrl(rawUrl)
        val oldNormalized = ConnectionSourcePolicy.normalizeJellyfinUrl(current.sharedJellyfinUrl)
        val changed = normalized != oldNormalized && oldNormalized.isNotBlank()
        val updatedProfiles = if (changed) {
            current.profiles.map { profile ->
                if (profile.jellyfinAccount.useSharedServer) {
                    profile.copy(
                        jellyfinAccount = profile.jellyfinAccount.copy(
                            enabled = false,
                            username = "",
                            userId = "",
                            accessToken = "",
                            sessionExpired = false,
                        ),
                    )
                } else {
                    profile
                }
            }
        } else {
            current.profiles
        }
        val updated = current.copy(
            profiles = updatedProfiles,
            sharedJellyfinUrl = normalized,
        )
        val active = updated.activeOrDefault()
        if (active != null && active.jellyfinAccount.useSharedServer) {
            projectActiveProfileLocked(active, updated)
        }
        persistRegistryLocked(updated, syncToAccount = hasAccountPresence(updated))
    }

    suspend fun syncRemoteAvatar(
        profileId: String,
        forceRefresh: Boolean = false,
    ): ProfileAvatarManager.AvatarSyncResult {
        val snapshot = registryMutex.withLock { ensureInitializedLocked() }
        val target = snapshot.findProfile(profileId)
            ?: return ProfileAvatarManager.AvatarSyncResult(false, null, 0L)
        val headerProfiles = KomorebiAccount(context).readHeaderProfiles() ?: HeaderProfileSettings()
        val result = avatarManager.syncRemoteAvatar(
            profile = target,
            sharedKonomiIp = snapshot.sharedKonomiIp,
            sharedKonomiPort = snapshot.sharedKonomiPort,
            sharedJellyfinUrl = snapshot.sharedJellyfinUrl,
            headerProfiles = headerProfiles,
            forceRefresh = forceRefresh,
        )
        if (result.updated) {
            registryMutex.withLock {
                val latest = ensureInitializedLocked()
                val latestTarget = latest.findProfile(profileId) ?: return@withLock
                val updatedTarget = latestTarget.copy(
                    avatar = latestTarget.avatar.copy(
                        cachedRemoteSource = result.resolvedSource,
                        cachedUpdatedAtMs = result.updatedAtMs,
                    ),
                )
                val updated = latest.copy(
                    profiles = latest.profiles.map { if (it.id == profileId) updatedTarget else it },
                )
                persistRegistryLocked(updated, syncToAccount = hasAccountPresence(updated))
            }
        }
        return result
    }

    suspend fun clearAllAvatarCaches() {
        avatarManager.clearAllAvatars()
        runCatching { context.imageLoader.memoryCache?.clear() }
        registryMutex.withLock {
            val current = ensureInitializedLocked()
            val updated = current.copy(
                profiles = current.profiles.map { profile ->
                    profile.copy(
                        avatar = profile.avatar.copy(
                            cachedRemoteSource = null,
                            cachedUpdatedAtMs = 0L,
                        ),
                    )
                },
            )
            persistRegistryLocked(updated, syncToAccount = hasAccountPresence(updated))
        }
    }

    private suspend fun ensureInitializedLocked(): ProfileRegistry {
        if (_initialized.value && lastPersistedJson != null) {
            return _registry.value
        }
        val persistedRaw = context.profileDataStore.data.first()[PROFILE_REGISTRY_JSON]
        if (!persistedRaw.isNullOrBlank()) {
            val parsed = parseRegistry(persistedRaw)
            if (parsed != null && parsed.profiles.isNotEmpty()) {
                val normalized = normalizeRegistry(parsed)
                lastPersistedJson = persistedRaw
                publishRegistry(normalized)
                val active = normalized.activeOrDefault()
                if (active != null) {
                    sessionStore.setActiveProfileId(active.id)
                }
                _initialized.value = true
                return normalized
            }
        }

        val seed = settingsRepository.readLegacyProfileMigrationSeed()
        if (seed.isPendingAccountRecovery) {
            return _registry.value
        }

        val existingAccount = KomorebiAccount(context).read()
        val accountProfiles = existingAccount?.profiles?.takeIf { it.profiles.isNotEmpty() }
        if (accountProfiles != null) {
            val normalized = normalizeRegistry(accountProfiles)
            val active = normalized.activeOrDefault()!!
            projectActiveProfileLocked(active, normalized)
            persistRegistryLocked(normalized, syncToAccount = false)
            _initialized.value = true
            return normalized
        }

        val legacySession = sessionStore.current()
        val ownerName = legacySession?.userName?.takeIf { it.isNotBlank() }
            ?: seed.jellyfin.username.takeIf { it.isNotBlank() }
            ?: defaultOwnerName(context)
        val deviceId = seed.jellyfin.deviceId.ifBlank { UUID.randomUUID().toString() }
        val now = System.currentTimeMillis()
        val ownerProfile = UserProfile(
            id = DEFAULT_OWNER_PROFILE_ID,
            name = ownerName,
            isOwner = true,
            createdAtMs = now,
            lastUsedAtMs = now,
            honomiAccount = ProfileHonomiAccount(
                useSharedServer = true,
                session = legacySession,
                sessionExpired = seed.honomiSessionExpired,
            ),
            jellyfinAccount = ProfileJellyfinAccount(
                useSharedServer = true,
                enabled = seed.jellyfin.enabled,
                username = seed.jellyfin.username,
                userId = seed.jellyfin.userId,
                accessToken = seed.jellyfin.accessToken,
                deviceId = deviceId,
                sessionExpired = seed.jellyfinSessionExpired,
            ),
            preferences = seed.uiPreferences,
        )
        val migrated = ProfileRegistry(
            schemaVersion = 1,
            profiles = listOf(ownerProfile),
            activeProfileId = DEFAULT_OWNER_PROFILE_ID,
            startupBehavior = ProfileStartupBehavior.ASK_WHEN_MULTIPLE,
            sharedKonomiIp = seed.konomiIp,
            sharedKonomiPort = seed.konomiPort,
            sharedJellyfinUrl = seed.jellyfin.url,
        )

        settingsRepository.normalizeLegacySmbServers(DEFAULT_OWNER_PROFILE_ID)
        settingsRepository.markLegacyProfileMigrationActive(DEFAULT_OWNER_PROFILE_ID, isOwner = true)
        sessionStore.setActiveProfileId(DEFAULT_OWNER_PROFILE_ID)
        val shouldSyncAccount = seed.hasConfiguredSettings || legacySession != null || existingAccount != null
        persistRegistryLocked(migrated, syncToAccount = shouldSyncAccount)
        _initialized.value = true
        return migrated
    }

    private suspend fun captureActiveProfileRuntimeLocked(current: ProfileRegistry): ProfileRegistry {
        val active = current.activeOrDefault() ?: return current
        val uiPrefs = settingsRepository.captureCurrentProfileUiPreferences()
        val jfSnapshot = settingsRepository.jellyfinSettingsSnapshot()
        val (jfExpired, honomiExpired) = settingsRepository.expiredSessions.first()
        val activeSession = if (sessionStore.currentProfileId() == active.id) {
            sessionStore.current()
        } else {
            active.honomiAccount.session
        }
        val updatedActive = active.copy(
            honomiAccount = active.honomiAccount.copy(
                session = activeSession,
                sessionExpired = honomiExpired,
            ),
            jellyfinAccount = active.jellyfinAccount.copy(
                enabled = jfSnapshot.enabled,
                username = jfSnapshot.username,
                userId = jfSnapshot.userId,
                accessToken = jfSnapshot.accessToken,
                deviceId = jfSnapshot.deviceId.ifBlank { active.jellyfinAccount.deviceId },
                sessionExpired = jfExpired,
            ),
            preferences = uiPrefs,
        )
        return current.copy(
            profiles = current.profiles.map { if (it.id == updatedActive.id) updatedActive else it },
        )
    }

    private suspend fun projectActiveProfileLocked(
        profile: UserProfile,
        registry: ProfileRegistry,
    ) {
        isProjecting = true
        try {
            settingsRepository.applyProfileProjection(profile, registry)
            sessionStore.replaceActiveSession(profile.honomiAccount.session, profile.id)
        } finally {
            isProjecting = false
        }
    }

    private suspend fun handleSessionMutationLocked(mutation: HonomiSessionStore.SessionMutation) {
        if (!_initialized.value || _activeProfile.value.isGuest) return
        val current = ensureInitializedLocked()
        val targetId = when (mutation) {
            is HonomiSessionStore.SessionMutation.Saved -> mutation.profileId
            is HonomiSessionStore.SessionMutation.Cleared -> mutation.profileId
        }
        if (targetId == GUEST_PROFILE_ID) return
        val target = current.findProfile(targetId) ?: current.activeOrDefault() ?: return
        val updatedAccount = when (mutation) {
            is HonomiSessionStore.SessionMutation.Saved -> target.honomiAccount.copy(
                session = mutation.session,
                sessionExpired = false,
            )
            is HonomiSessionStore.SessionMutation.Cleared -> target.honomiAccount.copy(
                session = null,
            )
        }
        val updatedTarget = target.copy(honomiAccount = updatedAccount)
        val updated = current.copy(
            profiles = current.profiles.map { if (it.id == updatedTarget.id) updatedTarget else it },
        )
        persistRegistryLocked(updated, syncToAccount = hasAccountPresence(updated))
    }

    private suspend fun handleSettingsMutationLocked(mutation: SettingsRepository.SettingsMutation) {
        if (!_initialized.value || _activeProfile.value.isGuest) return
        val current = ensureInitializedLocked()
        val active = current.activeOrDefault() ?: return
        val updated = when (mutation) {
            is SettingsRepository.SettingsMutation.HonomiSessionExpired -> {
                val updatedActive = active.copy(
                    honomiAccount = active.honomiAccount.copy(sessionExpired = mutation.expired),
                )
                current.copy(
                    profiles = current.profiles.map { if (it.id == updatedActive.id) updatedActive else it },
                )
            }

            is SettingsRepository.SettingsMutation.JellyfinChanged -> {
                val nextSharedUrl = if (active.jellyfinAccount.useSharedServer &&
                    (mutation.urlExplicitlyChanged || active.isOwner) &&
                    (mutation.urlExplicitlyChanged || mutation.snapshot.url.isNotBlank())
                ) {
                    mutation.snapshot.url
                } else {
                    current.sharedJellyfinUrl
                }
                val nextCustomUrl = if (!active.jellyfinAccount.useSharedServer &&
                    (mutation.urlExplicitlyChanged || mutation.snapshot.url.isNotBlank())
                ) {
                    mutation.snapshot.url
                } else {
                    active.jellyfinAccount.customUrl
                }
                val updatedActive = active.copy(
                    jellyfinAccount = active.jellyfinAccount.copy(
                        customUrl = nextCustomUrl,
                        enabled = mutation.snapshot.enabled,
                        username = mutation.snapshot.username,
                        userId = mutation.snapshot.userId,
                        accessToken = mutation.snapshot.accessToken,
                        deviceId = mutation.snapshot.deviceId.ifBlank { active.jellyfinAccount.deviceId },
                        sessionExpired = mutation.expired,
                    ),
                )
                current.copy(
                    profiles = current.profiles.map { if (it.id == updatedActive.id) updatedActive else it },
                    sharedJellyfinUrl = nextSharedUrl,
                )
            }

            is SettingsRepository.SettingsMutation.UiPreferencesChanged -> {
                val updatedActive = active.copy(preferences = mutation.prefs)
                current.copy(
                    profiles = current.profiles.map { if (it.id == updatedActive.id) updatedActive else it },
                )
            }

            is SettingsRepository.SettingsMutation.SharedKonomiChanged -> {
                val cleanIp = mutation.ip.trim().takeUnless { it == ConnectionSourcePolicy.KONOMI_PLACEHOLDER }.orEmpty()
                val cleanPort = mutation.port.trim().ifBlank { "7000" }
                if (active.honomiAccount.useSharedServer) {
                    current.copy(sharedKonomiIp = cleanIp, sharedKonomiPort = cleanPort)
                } else {
                    val updatedActive = active.copy(
                        honomiAccount = active.honomiAccount.copy(
                            customIp = cleanIp,
                            customPort = cleanPort,
                        ),
                    )
                    current.copy(
                        profiles = current.profiles.map { if (it.id == updatedActive.id) updatedActive else it },
                    )
                }
            }

            is SettingsRepository.SettingsMutation.ConnectionSettingsSaved -> {
                val cleanIp = mutation.konomiIp.trim().takeUnless { it == ConnectionSourcePolicy.KONOMI_PLACEHOLDER }.orEmpty()
                val cleanPort = mutation.konomiPort.trim().ifBlank { "7000" }
                val nextSharedIp = if (active.honomiAccount.useSharedServer) cleanIp else current.sharedKonomiIp
                val nextSharedPort = if (active.honomiAccount.useSharedServer) cleanPort else current.sharedKonomiPort
                val nextSharedJf = if (active.jellyfinAccount.useSharedServer) mutation.jellyfin.url else current.sharedJellyfinUrl
                val updatedActive = active.copy(
                    honomiAccount = if (active.honomiAccount.useSharedServer) {
                        active.honomiAccount
                    } else {
                        active.honomiAccount.copy(customIp = cleanIp, customPort = cleanPort)
                    },
                    jellyfinAccount = active.jellyfinAccount.copy(
                        customUrl = if (active.jellyfinAccount.useSharedServer) active.jellyfinAccount.customUrl else mutation.jellyfin.url,
                        enabled = mutation.jellyfin.enabled,
                        username = mutation.jellyfin.username,
                        userId = mutation.jellyfin.userId,
                        accessToken = mutation.jellyfin.accessToken,
                        deviceId = mutation.jellyfin.deviceId.ifBlank { active.jellyfinAccount.deviceId },
                    ),
                )
                current.copy(
                    profiles = current.profiles.map { if (it.id == updatedActive.id) updatedActive else it },
                    sharedKonomiIp = nextSharedIp,
                    sharedKonomiPort = nextSharedPort,
                    sharedJellyfinUrl = nextSharedJf,
                )
            }
        }
        persistRegistryLocked(updated, syncToAccount = hasAccountPresence(updated))
    }

    private suspend fun persistRegistryLocked(
        registry: ProfileRegistry,
        syncToAccount: Boolean,
        preserveGuestActive: Boolean = _activeProfile.value.isGuest,
    ) {
        val normalized = normalizeRegistry(registry)
        val json = gson.toJson(normalized)
        lastPersistedJson = json
        context.profileDataStore.edit { prefs ->
            prefs[PROFILE_REGISTRY_JSON] = json
        }
        if (syncToAccount) {
            KomorebiAccount(context).saveProfiles(normalized)
        }
        publishRegistry(normalized, preserveGuestActive = preserveGuestActive)
    }

    private fun publishRegistry(
        registry: ProfileRegistry,
        preserveGuestActive: Boolean = false,
    ) {
        _registry.value = registry
        if (preserveGuestActive && _activeProfile.value.isGuest) return
        val active = registry.activeOrDefault() ?: defaultFallbackProfile
        _activeProfile.value = active
        _activeProfileId.value = active.id
    }

    private fun parseRegistry(raw: String): ProfileRegistry? =
        runCatching { gson.fromJson(raw, ProfileRegistry::class.java) }.getOrNull()

    private fun normalizeRegistry(registry: ProfileRegistry): ProfileRegistry {
        val baseProfiles = if (registry.profiles.isEmpty()) listOf(defaultFallbackProfile) else registry.profiles
        val hasOwner = baseProfiles.any { it.isOwner }
        val fixedProfiles = if (hasOwner) {
            var ownerSeen = false
            baseProfiles.map { profile ->
                if (profile.isOwner && !ownerSeen) {
                    ownerSeen = true
                    profile
                } else if (profile.isOwner) {
                    profile.copy(isOwner = false)
                } else {
                    profile
                }
            }
        } else {
            baseProfiles.mapIndexed { idx, profile ->
                if (idx == 0) profile.copy(isOwner = true) else profile
            }
        }
        val activeId = fixedProfiles.firstOrNull { it.id == registry.activeProfileId }?.id
            ?: fixedProfiles.firstOrNull { it.isOwner }?.id
            ?: fixedProfiles.first().id
        return registry.copy(
            profiles = fixedProfiles,
            activeProfileId = activeId,
        )
    }

    private fun hasAccountPresence(registry: ProfileRegistry): Boolean =
        registry.profiles.size > 1 ||
            registry.sharedKonomiIp.isNotBlank() ||
            registry.sharedJellyfinUrl.isNotBlank() ||
            registry.profiles.any { it.honomiAccount.session != null || it.jellyfinAccount.isConfigured || it.hasPin } ||
            KomorebiAccount(context).read() != null

    private fun endpointsEqual(a: Pair<String, String>, b: Pair<String, String>): Boolean =
        formatKonomiOrigin(a.first, a.second) == formatKonomiOrigin(b.first, b.second)

    private fun formatKonomiOrigin(ip: String, port: String): String {
        val cleanIp = ip.trim()
        if (cleanIp.isEmpty() || cleanIp == ConnectionSourcePolicy.KONOMI_PLACEHOLDER) return ""
        return UrlBuilder.formatBaseUrl(cleanIp, port.trim().ifBlank { "7000" }, "https")
    }

    private fun defaultGuestName(context: Context): String {
        val locale = context.resources.configuration.locales.let {
            if (!it.isEmpty) it[0] else Locale.getDefault()
        }
        return when (locale.language.lowercase(Locale.ROOT)) {
            "ja" -> "ゲスト"
            "zh" -> {
                val scriptOrRegion = "${locale.script}_${locale.country}".uppercase(Locale.ROOT)
                if ("HANT" in scriptOrRegion || locale.country in setOf("TW", "HK", "MO")) {
                    "訪客"
                } else {
                    "访客"
                }
            }
            else -> "Guest"
        }
    }

    private fun defaultOwnerName(context: Context): String {
        val locale = context.resources.configuration.locales.let {
            if (!it.isEmpty) it[0] else Locale.getDefault()
        }
        return when (locale.language.lowercase(Locale.ROOT)) {
            "ja" -> "オーナー"
            "zh" -> {
                val scriptOrRegion = "${locale.script}_${locale.country}".uppercase(Locale.ROOT)
                if ("HANT" in scriptOrRegion || locale.country in setOf("TW", "HK", "MO")) {
                    "擁有者"
                } else {
                    "所有者"
                }
            }
            else -> "Owner"
        }
    }
}
