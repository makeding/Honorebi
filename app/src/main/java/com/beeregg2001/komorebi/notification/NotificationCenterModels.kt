package com.beeregg2001.komorebi.notification

import android.app.PendingIntent
import android.graphics.Bitmap
import android.media.session.MediaSession
import android.media.session.PlaybackState
import androidx.compose.runtime.Immutable

const val ERROR_CODE_NOTIFICATION_ACCESS_REQUIRED = "NOTIFICATION_ACCESS_REQUIRED"
const val ERROR_CODE_NOTIFICATION_SETTINGS_UNAVAILABLE = "NOTIFICATION_SETTINGS_UNAVAILABLE"

enum class NotificationAccessStatus {
    GRANTED,
    REQUIRED,
    SETTINGS_UNAVAILABLE,
}

enum class NotificationSettingsOpenResult {
    OPENED_LISTENER_SETTINGS,
    OPENED_SYSTEM_SETTINGS,
    UNAVAILABLE,
}

enum class MediaTransportAction {
    PLAY,
    PAUSE,
    PLAY_PAUSE,
    SKIP_TO_NEXT,
    SKIP_TO_PREVIOUS,
    STOP,
}

@Immutable
data class SystemNotificationItem(
    val key: String,
    val packageName: String,
    val appLabel: String,
    val title: String,
    val text: String,
    val postTimeMs: Long,
    val isClearable: Boolean,
    val isOngoing: Boolean = !isClearable,
    val contentIntent: PendingIntent? = null,
    val appIcon: Bitmap? = null,
)

@Immutable
data class ExternalMediaSessionState(
    val sessionToken: MediaSession.Token? = null,
    val sessionKey: String,
    val packageName: String,
    val appLabel: String,
    val title: String,
    val subtitle: String,
    val playbackState: Int,
    val isPlaying: Boolean,
    val isBuffering: Boolean,
    val isActiveForStrip: Boolean,
    val positionMs: Long,
    val durationMs: Long,
    val playbackSpeed: Float,
    val lastPositionUpdateTimeMs: Long,
    val canPlay: Boolean,
    val canPause: Boolean,
    val canSkipToNext: Boolean,
    val canSkipToPrevious: Boolean,
    val canStop: Boolean,
    val artwork: Bitmap? = null,
    val artworkUri: String? = null,
    val sessionActivity: PendingIntent? = null,
) {
    fun computeLivePositionMs(nowElapsedRealtimeMs: Long): Long =
        computeLivePlaybackPositionMs(
            positionMs = positionMs,
            durationMs = durationMs,
            playbackSpeed = playbackSpeed,
            lastUpdateElapsedMs = lastPositionUpdateTimeMs,
            nowElapsedMs = nowElapsedRealtimeMs,
            isPlaying = isPlaying,
        )
}

@Immutable
data class InternalNowPlayingState(
    val title: String,
    val subtitle: String = "",
    val badgeLabel: String = "再生中",
    val isPlaying: Boolean = true,
    val artworkUrl: String? = null,
    val artworkHeaders: Map<String, String> = emptyMap(),
    val isAudioOnly: Boolean = false,
    val canSkipToPrevious: Boolean = false,
    val canSkipToNext: Boolean = false,
    val pillLabel: String = badgeLabel,
)

@Immutable
sealed interface LauncherMediaPillState {
    data object None : LauncherMediaPillState

    data class InternalMiniPlayer(
        val label: String = "再生中",
    ) : LauncherMediaPillState

    data class ExternalMedia(
        val sessionKey: String,
        val packageName: String,
        val title: String,
        val appLabel: String,
        val isPlaying: Boolean,
    ) : LauncherMediaPillState {
        val displayLabel: String
            get() = title.ifBlank { appLabel }
    }
}

@Immutable
data class NotificationCenterUiState(
    val accessStatus: NotificationAccessStatus = NotificationAccessStatus.REQUIRED,
    val isAccessGranted: Boolean = false,
    val notifications: List<SystemNotificationItem> = emptyList(),
    val externalMediaSessions: List<ExternalMediaSessionState> = emptyList(),
    val adbGrantCommand: String = "",
    val seenOngoingSignatures: Map<String, String> = emptyMap(),
    val isOngoingCollapsed: Boolean = false,
    val isOngoingStateLoaded: Boolean = true,
) {
    val notificationCount: Int
        get() = notifications.size

    val regularNotifications: List<SystemNotificationItem>
        get() = notifications.filterNot { it.isOngoing }

    val ongoingNotifications: List<SystemNotificationItem>
        get() = notifications.filter { it.isOngoing }

    val unseenOngoingCount: Int
        get() = if (!isOngoingStateLoaded) {
            0
        } else {
            notifications.count { isOngoingNotificationUnseen(it, seenOngoingSignatures) }
        }

    val badgeNotificationCount: Int
        get() = resolveNotificationBadgeCount(
            notifications = notifications,
            seenOngoingSignatures = seenOngoingSignatures,
            ongoingSeenStateLoaded = isOngoingStateLoaded,
        )

    val clearableCount: Int
        get() = notifications.count { it.isClearable }

    val activeExternalMedia: ExternalMediaSessionState?
        get() = externalMediaSessions.firstOrNull { it.isActiveForStrip }

    fun resolveMediaPillState(internalNowPlaying: InternalNowPlayingState?): LauncherMediaPillState =
        resolveLauncherMediaPillState(internalNowPlaying, externalMediaSessions)
}

internal fun ongoingNotificationSignature(item: SystemNotificationItem): String =
    "${item.packageName}\u0000${item.title}\u0000${item.text}"

internal fun isOngoingNotificationUnseen(
    item: SystemNotificationItem,
    seenOngoingSignatures: Map<String, String>,
): Boolean {
    if (!item.isOngoing) return false
    return seenOngoingSignatures[item.key] != ongoingNotificationSignature(item)
}

internal fun resolveNotificationBadgeCount(
    notifications: List<SystemNotificationItem>,
    seenOngoingSignatures: Map<String, String>,
    ongoingSeenStateLoaded: Boolean = true,
): Int {
    val regularCount = notifications.count { !it.isOngoing }
    val ongoingBadgeCount = if (!ongoingSeenStateLoaded) {
        0
    } else {
        notifications.count { isOngoingNotificationUnseen(it, seenOngoingSignatures) }
    }
    return regularCount + ongoingBadgeCount
}

internal fun mergeSeenOngoingSignatures(
    existing: Map<String, String>,
    notifications: List<SystemNotificationItem>,
    maxEntries: Int = 64,
): Map<String, String> {
    val ongoingItems = notifications.filter { it.isOngoing }
    if (ongoingItems.isEmpty()) return existing
    val updated = LinkedHashMap<String, String>(existing.size + ongoingItems.size)
    updated.putAll(existing)
    var changed = false
    for (item in ongoingItems) {
        val signature = ongoingNotificationSignature(item)
        if (updated[item.key] != signature) {
            changed = true
        }
        // Re-insert so most recently seen entries stay at the tail for bounded pruning.
        updated.remove(item.key)
        updated[item.key] = signature
    }
    if (!changed) return existing
    while (updated.size > maxEntries) {
        val oldestKey = updated.keys.firstOrNull() ?: break
        updated.remove(oldestKey)
    }
    return updated
}

fun resolveLauncherMediaPillState(
    internalNowPlaying: InternalNowPlayingState?,
    externalSessions: List<ExternalMediaSessionState>,
): LauncherMediaPillState {
    if (internalNowPlaying != null) {
        return LauncherMediaPillState.InternalMiniPlayer(
            label = internalNowPlaying.pillLabel.ifBlank {
                internalNowPlaying.badgeLabel.ifBlank { "再生中" }
            },
        )
    }
    val activeExternal = externalSessions.firstOrNull { it.isActiveForStrip }
    if (activeExternal != null) {
        return LauncherMediaPillState.ExternalMedia(
            sessionKey = activeExternal.sessionKey,
            packageName = activeExternal.packageName,
            title = activeExternal.title,
            appLabel = activeExternal.appLabel,
            isPlaying = activeExternal.isPlaying,
        )
    }
    return LauncherMediaPillState.None
}

internal fun isPlaybackStateActiveForStrip(state: Int): Boolean =
    state == PlaybackState.STATE_PLAYING || state == PlaybackState.STATE_BUFFERING

internal fun computeLivePlaybackPositionMs(
    positionMs: Long,
    durationMs: Long,
    playbackSpeed: Float,
    lastUpdateElapsedMs: Long,
    nowElapsedMs: Long,
    isPlaying: Boolean,
): Long {
    val safePosition = positionMs.coerceAtLeast(0L)
    if (durationMs <= 0L) {
        if (!isPlaying) return safePosition
        val deltaMs = (nowElapsedMs - lastUpdateElapsedMs).coerceAtLeast(0L)
        val speed = if (playbackSpeed > 0f) playbackSpeed else 1f
        return (safePosition + (deltaMs * speed).toLong()).coerceAtLeast(0L)
    }
    if (!isPlaying) return safePosition.coerceIn(0L, durationMs)
    val deltaMs = (nowElapsedMs - lastUpdateElapsedMs).coerceAtLeast(0L)
    val speed = if (playbackSpeed > 0f) playbackSpeed else 1f
    val projected = safePosition + (deltaMs * speed).toLong()
    return projected.coerceIn(0L, durationMs)
}
