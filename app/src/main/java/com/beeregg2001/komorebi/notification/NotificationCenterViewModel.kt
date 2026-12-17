package com.beeregg2001.komorebi.notification

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.beeregg2001.komorebi.data.SettingsRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import javax.inject.Inject

private data class PersistedNotificationPrefs(
    val seenOngoingSignatures: Map<String, String>,
    val isOngoingCollapsed: Boolean,
)

private data class RepoNotificationSnapshot(
    val accessStatus: NotificationAccessStatus,
    val isAccessGranted: Boolean,
    val notifications: List<SystemNotificationItem>,
    val externalMediaSessions: List<ExternalMediaSessionState>,
)

private data class EffectiveOngoingPrefs(
    val seenOngoingSignatures: Map<String, String>,
    val isOngoingCollapsed: Boolean,
    val isLoaded: Boolean,
)

@HiltViewModel
class NotificationCenterViewModel @Inject constructor(
    private val repository: NotificationCenterRepository,
    private val settingsRepository: SettingsRepository,
) : ViewModel() {

    private val seenWriteMutex = Mutex()
    private val pendingSeenSignatures = MutableStateFlow<Map<String, String>?>(null)
    private val pendingOngoingCollapsed = MutableStateFlow<Boolean?>(null)

    private val persistedPrefs: StateFlow<PersistedNotificationPrefs?> = combine(
        settingsRepository.notificationSeenOngoingSignatures,
        settingsRepository.notificationOngoingCollapsed,
    ) { seenSignatures, isOngoingCollapsed ->
        PersistedNotificationPrefs(
            seenOngoingSignatures = seenSignatures,
            isOngoingCollapsed = isOngoingCollapsed,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = null,
    )

    private val repoSnapshot = combine(
        repository.accessStatus,
        repository.isAccessGranted,
        repository.notifications,
        repository.externalMediaSessions,
    ) { accessStatus, isAccessGranted, notifications, externalMediaSessions ->
        RepoNotificationSnapshot(
            accessStatus = accessStatus,
            isAccessGranted = isAccessGranted,
            notifications = notifications,
            externalMediaSessions = externalMediaSessions,
        )
    }

    private val effectiveOngoingPrefs = combine(
        persistedPrefs,
        pendingSeenSignatures,
        pendingOngoingCollapsed,
    ) { persisted, pendingSeen, pendingCollapsed ->
        EffectiveOngoingPrefs(
            seenOngoingSignatures = pendingSeen ?: persisted?.seenOngoingSignatures.orEmpty(),
            isOngoingCollapsed = pendingCollapsed ?: persisted?.isOngoingCollapsed ?: false,
            isLoaded = persisted != null || pendingSeen != null,
        )
    }

    val uiState: StateFlow<NotificationCenterUiState> = combine(
        repoSnapshot,
        effectiveOngoingPrefs,
    ) { repo, ongoing ->
        NotificationCenterUiState(
            accessStatus = repo.accessStatus,
            isAccessGranted = repo.isAccessGranted,
            notifications = repo.notifications,
            externalMediaSessions = repo.externalMediaSessions,
            adbGrantCommand = repository.adbGrantCommand,
            seenOngoingSignatures = ongoing.seenOngoingSignatures,
            isOngoingCollapsed = ongoing.isOngoingCollapsed,
            isOngoingStateLoaded = ongoing.isLoaded,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = NotificationCenterUiState(
            accessStatus = repository.accessStatus.value,
            isAccessGranted = repository.isAccessGranted.value,
            notifications = repository.notifications.value,
            externalMediaSessions = repository.externalMediaSessions.value,
            adbGrantCommand = repository.adbGrantCommand,
            seenOngoingSignatures = pendingSeenSignatures.value
                ?: persistedPrefs.value?.seenOngoingSignatures.orEmpty(),
            isOngoingCollapsed = pendingOngoingCollapsed.value
                ?: persistedPrefs.value?.isOngoingCollapsed
                ?: false,
            isOngoingStateLoaded = persistedPrefs.value != null || pendingSeenSignatures.value != null,
        ),
    )

    fun refreshAccessStatus() {
        repository.refreshAccessStatus()
    }

    fun markOngoingNotificationsSeen() {
        val ongoingItems = repository.notifications.value.filter { it.isOngoing }
        if (ongoingItems.isEmpty()) return
        val base = pendingSeenSignatures.value
            ?: persistedPrefs.value?.seenOngoingSignatures.orEmpty()
        val merged = mergeSeenOngoingSignatures(base, ongoingItems)
        if (merged == base) return
        pendingSeenSignatures.value = merged
        viewModelScope.launch {
            seenWriteMutex.withLock {
                val latestPersisted = settingsRepository.notificationSeenOngoingSignatures.first()
                val finalMerged = mergeSeenOngoingSignatures(latestPersisted, ongoingItems)
                pendingSeenSignatures.value = finalMerged
                settingsRepository.saveNotificationSeenOngoingSignatures(finalMerged)
            }
        }
    }

    fun setOngoingNotificationsCollapsed(collapsed: Boolean) {
        pendingOngoingCollapsed.value = collapsed
        viewModelScope.launch {
            settingsRepository.setNotificationOngoingCollapsed(collapsed)
        }
    }

    fun toggleOngoingNotificationsCollapsed() {
        setOngoingNotificationsCollapsed(!uiState.value.isOngoingCollapsed)
    }

    fun dismissNotification(key: String) {
        repository.dismissNotification(key)
    }

    fun clearAllClearable() {
        repository.clearAllClearable()
    }

    fun openNotification(
        item: SystemNotificationItem,
        onBeforeLaunch: () -> Unit = {},
    ): Boolean = repository.openNotification(item, onBeforeLaunch)

    fun sendMediaAction(
        session: ExternalMediaSessionState,
        action: MediaTransportAction,
    ): Boolean {
        val token = session.sessionToken
        return if (token != null) {
            repository.sendMediaAction(token, action)
        } else {
            repository.sendMediaAction(session.sessionKey, action)
        }
    }

    fun openMediaApp(
        session: ExternalMediaSessionState,
        onBeforeLaunch: () -> Unit = {},
    ): Boolean = repository.openMediaApp(session, onBeforeLaunch)

    fun openNotificationListenerSettings(
        context: Context,
        onBeforeLaunch: () -> Unit = {},
    ): NotificationSettingsOpenResult =
        repository.openNotificationListenerSettings(context, onBeforeLaunch)
}
