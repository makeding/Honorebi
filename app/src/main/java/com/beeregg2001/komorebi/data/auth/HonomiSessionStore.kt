package com.beeregg2001.komorebi.data.auth

import android.content.Context
import android.os.Looper
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.UUID
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.inject.Inject
import javax.inject.Singleton
import com.beeregg2001.komorebi.data.account.KomorebiAccount
import com.beeregg2001.komorebi.data.profile.DEFAULT_OWNER_PROFILE_ID

@androidx.annotation.Keep
data class HonomiSession(val origin: String, val token: String, val userId: Int, val userName: String, val honoLink: String? = null)

@Singleton
class HonomiSessionStore @Inject constructor(@ApplicationContext context: Context) {
    sealed interface SessionMutation {
        data class Saved(val profileId: String, val session: HonomiSession) : SessionMutation
        data class Cleared(val profileId: String) : SessionMutation
    }

    private val preferences = context.getSharedPreferences("honomi_session", Context.MODE_PRIVATE)
    private val account = KomorebiAccount(context)

    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile
    private var activeProfileId: String = DEFAULT_OWNER_PROFILE_ID

    @Volatile
    private var cachedSession: HonomiSession? = null

    @Volatile
    private var isLoaded: Boolean = false

    private val _sessionFlow = MutableStateFlow<HonomiSession?>(null)
    val sessionFlow: StateFlow<HonomiSession?> = _sessionFlow.asStateFlow()

    private val _sessionMutations = MutableSharedFlow<SessionMutation>(extraBufferCapacity = 16)
    val sessionMutations: SharedFlow<SessionMutation> = _sessionMutations.asSharedFlow()

    init {
        warmUpAsync()
    }

    private fun warmUpAsync() {
        ioScope.launch {
            ensureLoaded()
        }
    }

    private fun isMainThread(): Boolean = runCatching {
        Looper.myLooper() != null && Looper.myLooper() == Looper.getMainLooper()
    }.getOrDefault(false)

    private fun ensureLoaded() {
        if (isLoaded) return
        synchronized(this) {
            if (isLoaded) return
            val record = account.read()
            val legacy = if (!preferences.getBoolean(KEY_SESSION_MIGRATED, false)) load() else null
            if (record?.session != null) {
                cachedSession = record.session
            } else if (legacy != null) {
                account.update(create = true) { it.copy(session = legacy) }
                cachedSession = legacy
            }
            preferences.edit().putBoolean(KEY_SESSION_MIGRATED, true)
                .remove(KEY_IV).remove(KEY_TOKEN).remove(KEY_ORIGIN).remove(KEY_USER_ID).remove(KEY_USER_NAME).apply()
            _sessionFlow.value = cachedSession
            isLoaded = true
        }
    }

    fun current(): HonomiSession? {
        if (isMainThread()) {
            if (!isLoaded) {
                warmUpAsync()
            }
            return cachedSession
        }
        ensureLoaded()
        return account.read()?.session.also {
            cachedSession = it
            _sessionFlow.value = it
        }
    }

    fun currentProfileId(): String = activeProfileId

    fun setActiveProfileId(profileId: String) {
        activeProfileId = profileId.ifBlank { DEFAULT_OWNER_PROFILE_ID }
    }

    /**
     * Atomically replaces the active session slot during a profile switch without emitting a
     * user logout/login mutation or clobbering other profiles' saved sessions in ProfileRegistry.
     */
    @Synchronized
    fun replaceActiveSession(
        session: HonomiSession?,
        profileId: String = activeProfileId,
    ) {
        activeProfileId = profileId.ifBlank { DEFAULT_OWNER_PROFILE_ID }
        account.update(create = session != null) { it.copy(session = session) }
        preferences.edit().putBoolean(KEY_SESSION_MIGRATED, true).commit()
        cachedSession = session
        isLoaded = true
        _sessionFlow.value = session
    }

    @Synchronized
    fun reloadFromAccount(): HonomiSession? {
        val loaded = account.read()?.session
        cachedSession = loaded
        isLoaded = true
        _sessionFlow.value = loaded
        return loaded
    }

    /** A background request is only valid for the exact authenticated session that queued it. */
    fun isCurrent(session: HonomiSession): Boolean {
        return current() == session
    }

    /** HonomiTV 側で複数台のテレビを区別する、インストール単位の固定 ID。 */
    fun remoteDeviceId(): String {
        preferences.getString(KEY_REMOTE_DEVICE_ID, null)?.let { return it }
        val deviceId = UUID.randomUUID().toString()
        preferences.edit().putString(KEY_REMOTE_DEVICE_ID, deviceId).apply()
        return deviceId
    }

    private fun historyOwnerKey(profileId: String): String =
        "$KEY_HISTORY_OWNER_PREFIX${profileId.ifBlank { DEFAULT_OWNER_PROFILE_ID }}"

    fun historyOwner(profileId: String = activeProfileId): String? {
        val normalizedId = profileId.ifBlank { DEFAULT_OWNER_PROFILE_ID }
        val key = historyOwnerKey(normalizedId)
        val existing = preferences.getString(key, null)
        if (existing != null) return existing
        if (normalizedId == DEFAULT_OWNER_PROFILE_ID) {
            val legacy = preferences.getString(KEY_HISTORY_OWNER, null)
            if (legacy != null) {
                preferences.edit()
                    .putString(key, legacy)
                    .remove(KEY_HISTORY_OWNER)
                    .apply()
                return legacy
            }
        }
        return null
    }

    fun markHistoryOwner(session: HonomiSession, profileId: String = activeProfileId) {
        val normalizedId = profileId.ifBlank { DEFAULT_OWNER_PROFILE_ID }
        preferences.edit().putString(historyOwnerKey(normalizedId), identity(session)).apply()
    }

    fun isHistoryOwner(session: HonomiSession, profileId: String = activeProfileId): Boolean =
        historyOwner(profileId) == identity(session)

    fun clearHistoryOwner(profileId: String) {
        val normalizedId = profileId.ifBlank { DEFAULT_OWNER_PROFILE_ID }
        preferences.edit().remove(historyOwnerKey(normalizedId)).apply()
    }

    @Synchronized
    fun save(session: HonomiSession) {
        account.update(create = true) { it.copy(session = session) }
        preferences.edit().putBoolean(KEY_SESSION_MIGRATED, true).commit()
        cachedSession = session
        isLoaded = true
        _sessionFlow.value = session
        _sessionMutations.tryEmit(SessionMutation.Saved(activeProfileId, session))
    }

    @Synchronized
    fun clear() {
        account.update { it.copy(session = null) }
        preferences.edit()
            .remove(KEY_IV)
            .remove(KEY_TOKEN)
            .remove(KEY_ORIGIN)
            .remove(KEY_USER_ID)
            .remove(KEY_USER_NAME)
            .apply()
        cachedSession = null
        isLoaded = true
        _sessionFlow.value = null
        _sessionMutations.tryEmit(SessionMutation.Cleared(activeProfileId))
    }

    private fun load(): HonomiSession? = runCatching {
        val iv = Base64.decode(preferences.getString(KEY_IV, null) ?: return null, Base64.NO_WRAP)
        val encrypted = Base64.decode(preferences.getString(KEY_TOKEN, null) ?: return null, Base64.NO_WRAP)
        val origin = preferences.getString(KEY_ORIGIN, null) ?: return null
        val userName = preferences.getString(KEY_USER_NAME, null) ?: return null
        val userId = preferences.getInt(KEY_USER_ID, -1).takeIf { it >= 0 } ?: return null
        val cipher = Cipher.getInstance(TRANSFORMATION).apply {
            init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(128, iv))
        }
        HonomiSession(origin, String(cipher.doFinal(encrypted), Charsets.UTF_8), userId, userName)
    }.getOrElse {
        preferences.edit()
            .remove(KEY_IV)
            .remove(KEY_TOKEN)
            .remove(KEY_ORIGIN)
            .remove(KEY_USER_ID)
            .remove(KEY_USER_NAME)
            .apply()
        null
    }

    internal fun sealBinding(token: String, binding: String): String {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        cipher.updateAAD(token.toByteArray())
        return Base64.encodeToString(cipher.iv + cipher.doFinal(binding.toByteArray()), Base64.NO_WRAP)
    }

    internal fun openBinding(session: HonomiSession): String = openBinding(session.token, requireNotNull(session.honoLink))

    internal fun openBinding(token: String, encrypted: String): String {
        val bytes = Base64.decode(encrypted, Base64.NO_WRAP)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(128, bytes, 0, 12))
        cipher.updateAAD(token.toByteArray())
        return String(cipher.doFinal(bytes, 12, bytes.size - 12), Charsets.UTF_8)
    }

    private fun getOrCreateKey(): SecretKey {
        val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (keyStore.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").run {
            init(
                KeyGenParameterSpec.Builder(
                    KEY_ALIAS,
                    KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
                ).setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .build()
            )
            generateKey()
        }
    }

    private fun identity(session: HonomiSession): String = "${session.origin}|${session.userId}"

    private companion object {
        const val KEY_ALIAS = "komorebi_honomi_session_v1"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val KEY_IV = "iv"
        const val KEY_TOKEN = "token"
        const val KEY_ORIGIN = "origin"
        const val KEY_USER_ID = "user_id"
        const val KEY_USER_NAME = "user_name"
        const val KEY_HISTORY_OWNER = "history_owner"
        const val KEY_HISTORY_OWNER_PREFIX = "history_owner_"
        const val KEY_REMOTE_DEVICE_ID = "remote_device_id"
        const val KEY_SESSION_MIGRATED = "system_account_session_migrated"
    }
}
