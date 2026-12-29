package com.beeregg2001.komorebi.ui.screensaver

import com.beeregg2001.komorebi.R
import android.content.Context
import androidx.compose.ui.res.stringResource
import dagger.hilt.android.qualifiers.ApplicationContext

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Event
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.beeregg2001.komorebi.data.model.ReserveItem
import com.beeregg2001.komorebi.data.repository.NHKExclusionRepository
import com.beeregg2001.komorebi.data.repository.ReserveProvider
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import java.time.Instant
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.delay
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first

private val upcomingStartFormat = DateTimeFormatter.ofPattern("M/d (EEE) HH:mm", Locale.JAPANESE)

data class UpcomingRecording(
    val startsAt: Instant,
    val channelName: String,
    val title: String,
)

sealed interface UpcomingRecordingsState {
    data object Loading : UpcomingRecordingsState
    data class Content(val recordings: List<UpcomingRecording>) : UpcomingRecordingsState
    data object Empty : UpcomingRecordingsState
    data class Error(val detail: String) : UpcomingRecordingsState
}

/** Returns future, enabled reservations in actual start-time order. */
internal fun selectUpcomingRecordings(
    reservations: List<ReserveItem>,
    now: Instant = Instant.now(),
): List<UpcomingRecording> = reservations.mapNotNull { reservation ->
    if (!reservation.recordSettings.isEnabled) return@mapNotNull null
    val start = parseReservationStart(reservation.program.startTime) ?: return@mapNotNull null
    if (!start.isAfter(now)) return@mapNotNull null
    UpcomingRecording(start, reservation.channel.name, reservation.program.title)
}.sortedBy(UpcomingRecording::startsAt).take(3)

private fun parseReservationStart(value: String): Instant? = runCatching {
    OffsetDateTime.parse(value).toInstant()
}.recoverCatching {
    Instant.parse(value)
}.getOrNull()

internal fun shouldShowUpcomingRecordings(
    isProfileGateLocked: Boolean,
    activeProfileHasPin: Boolean,
): Boolean = !isProfileGateLocked && !activeProfileHasPin

/** Shared source for the in-app screensaver, preview, and Android Dream. */
@Singleton
class UpcomingRecordingsSource @Inject constructor(
    private val reserveProvider: ReserveProvider,
    private val nhkExclusionRepository: NHKExclusionRepository,
    private val profileRepository: com.beeregg2001.komorebi.data.profile.ProfileRepository,
    @ApplicationContext private val context: Context,
) {
    private val _state = MutableStateFlow<UpcomingRecordingsState>(UpcomingRecordingsState.Loading)
    val state: StateFlow<UpcomingRecordingsState> = _state.asStateFlow()

    val isPrivacyHidden: kotlinx.coroutines.flow.Flow<Boolean> = kotlinx.coroutines.flow.combine(
        profileRepository.isProfileGateLocked,
        profileRepository.activeProfile,
    ) { gateLocked, activeProfile ->
        !shouldShowUpcomingRecordings(gateLocked, activeProfile.hasPin)
    }

    suspend fun refresh() {
        if (!shouldShowUpcomingRecordings(
                isProfileGateLocked = profileRepository.isProfileGateLocked.value,
                activeProfileHasPin = profileRepository.activeProfile.value.hasPin,
            )
        ) {
            _state.value = UpcomingRecordingsState.Empty
            return
        }
        try {
            nhkExclusionRepository.state.filter { it.isLoaded }.first()
            reserveProvider.getReserves().fold(
                onSuccess = { reservations ->
                    val visible = reservations.filterNot(nhkExclusionRepository::isExcluded)
                    val upcoming = selectUpcomingRecordings(visible)
                    _state.value = if (upcoming.isEmpty()) UpcomingRecordingsState.Empty
                    else UpcomingRecordingsState.Content(upcoming)
                },
                onFailure = { failure ->
                    _state.value = UpcomingRecordingsState.Error(failure.safeUpcomingDetail(context))
                },
            )
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Throwable) {
            _state.value = UpcomingRecordingsState.Error(failure.safeUpcomingDetail(context))
        }
    }
}

private fun Throwable.safeUpcomingDetail(context: Context): String = when (this) {
    is java.net.UnknownHostException,
    is java.net.ConnectException,
    is java.net.SocketTimeoutException -> context.getString(R.string.screensaver_recordings_network_error)
    is UnsupportedOperationException -> context.getString(R.string.screensaver_recordings_unsupported)
    is retrofit2.HttpException -> when (code()) {
        401, 403 -> context.getString(R.string.screensaver_recordings_auth_error, code())
        else -> context.getString(R.string.screensaver_recordings_http_error, code())
    }
    else -> context.getString(R.string.screensaver_recordings_fetch_error)
}

@EntryPoint
@InstallIn(SingletonComponent::class)
interface UpcomingRecordingsEntryPoint {
    fun upcomingRecordingsSource(): UpcomingRecordingsSource
}

@Composable
fun rememberUpcomingRecordingsSource(): UpcomingRecordingsSource? {
    val appContext = LocalContext.current.applicationContext
    return remember(appContext) {
        runCatching {
            EntryPointAccessors.fromApplication(
                appContext,
                UpcomingRecordingsEntryPoint::class.java,
            ).upcomingRecordingsSource()
        }.getOrNull()
    }
}

/** Fetches only while the optional panel is both enabled and visible. */
@Composable
fun rememberUpcomingRecordings(
    enabled: Boolean,
    visible: Boolean,
    source: UpcomingRecordingsSource? = rememberUpcomingRecordingsSource(),
): UpcomingRecordingsState? {
    if (!enabled || !visible) return null
    if (source == null) return UpcomingRecordingsState.Error(stringResource(R.string.screensaver_recordings_unavailable))
    val isPrivacyHidden by source.isPrivacyHidden.collectAsStateWithLifecycle(initialValue = false)
    if (isPrivacyHidden) return null
    val state by source.state.collectAsStateWithLifecycle()
    LaunchedEffect(source, enabled, visible, isPrivacyHidden) {
        while (enabled && visible && !isPrivacyHidden) {
            source.refresh()
            delay(60_000)
        }
    }
    return state
}

@Composable
internal fun UpcomingRecordingsPanel(
    state: UpcomingRecordingsState,
    modifier: Modifier = Modifier,
) {
    val contentColor = androidx.compose.ui.graphics.Color.White
    var clock by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(Instant.now()) }
    LaunchedEffect(state) {
        while (true) {
            clock = Instant.now()
            delay(1_000)
        }
    }
    val renderedState = when (state) {
        is UpcomingRecordingsState.Content -> state.recordings
            .filter { it.startsAt.isAfter(clock) }
            .let { if (it.isEmpty()) UpcomingRecordingsState.Empty else UpcomingRecordingsState.Content(it) }
        else -> state
    }
    Column(
        modifier = modifier
            .testTag("screensaver-upcoming-panel")
            .width(420.dp)
            .height(270.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.58f))
            .padding(horizontal = 28.dp, vertical = 22.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        androidx.compose.foundation.layout.Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Default.Event, contentDescription = null, tint = contentColor)
            Text(
                stringResource(R.string.screensaver_recordings_title),
                modifier = Modifier.padding(start = 10.dp),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = contentColor,
            )
        }
        when (renderedState) {
            UpcomingRecordingsState.Loading -> Text(stringResource(R.string.screensaver_recordings_loading), style = MaterialTheme.typography.bodyMedium, color = contentColor)
            UpcomingRecordingsState.Empty -> Text(stringResource(R.string.screensaver_recordings_empty), style = MaterialTheme.typography.bodyMedium, color = contentColor)
            is UpcomingRecordingsState.Error -> Text(
                stringResource(R.string.screensaver_recordings_error, renderedState.detail),
                style = MaterialTheme.typography.bodyMedium,
                color = contentColor,
            )
            is UpcomingRecordingsState.Content -> {
                renderedState.recordings.forEach { recording ->
                    val local = recording.startsAt.atZone(ZoneId.systemDefault())
                    val start = local.format(upcomingStartFormat)
                    Column(Modifier.height(54.dp)) {
                        Text(
                            "$start  ${recording.channelName}",
                            style = MaterialTheme.typography.labelLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            color = contentColor.copy(alpha = 0.85f),
                        )
                        Text(
                            recording.title,
                            modifier = Modifier.fillMaxWidth(),
                            style = MaterialTheme.typography.bodyLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            color = contentColor,
                        )
                    }
                }
                repeat(3 - renderedState.recordings.size) { Spacer(Modifier.height(54.dp)) }
            }
        }
    }
}
