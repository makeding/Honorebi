@file:OptIn(androidx.tv.material3.ExperimentalTvMaterial3Api::class)

package com.beeregg2001.komorebi.ui.home
import androidx.compose.ui.res.stringResource
import com.beeregg2001.komorebi.R

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.beeregg2001.komorebi.ui.components.ConnectionFailureReason
import com.beeregg2001.komorebi.ui.theme.KomorebiTheme

internal const val HOME_CONNECTION_FEEDBACK_SLOT_TAG = "home-connection-feedback-slot"
internal const val HOME_CONNECTION_FEEDBACK_SLOT_HEIGHT_DP = 72

internal enum class HomeConnectionFeedbackKind {
    Hidden,
    BackendFailure,
    Recovering,
}

internal data class HomeConnectionFeedbackState(
    val kind: HomeConnectionFeedbackKind,
    val reason: String? = null,
)

/**
 * Device-offline state is already indicated by the top-right network status icon,
 * so the home banner stays hidden while offline or during silent wake/reconnect recovery.
 * [HomeConnectionFeedbackKind.Recovering] only appears when recovering from an already-visible
 * backend failure.
 */
internal fun homeConnectionFeedbackState(
    networkAvailable: Boolean,
    hasBackendFailure: Boolean,
    backendFailureReason: String?,
    recoveryInProgress: Boolean,
): HomeConnectionFeedbackState = when {
    !networkAvailable -> HomeConnectionFeedbackState(HomeConnectionFeedbackKind.Hidden)
    hasBackendFailure && recoveryInProgress -> HomeConnectionFeedbackState(
        HomeConnectionFeedbackKind.Recovering,
        backendFailureReason?.takeIf { it.isNotBlank() },
    )
    hasBackendFailure -> HomeConnectionFeedbackState(
        HomeConnectionFeedbackKind.BackendFailure,
        backendFailureReason?.takeIf { it.isNotBlank() },
    )
    else -> HomeConnectionFeedbackState(HomeConnectionFeedbackKind.Hidden)
}

/**
 * Permanent overlay slot: connection changes never reflow retained home content.
 * Purely informational — none of it takes focus or accepts clicks.
 */
@Composable
internal fun HomeConnectionFeedback(
    state: HomeConnectionFeedbackState,
    modifier: Modifier = Modifier,
) {
    val colors = KomorebiTheme.colors
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(HOME_CONNECTION_FEEDBACK_SLOT_HEIGHT_DP.dp)
            .testTag(HOME_CONNECTION_FEEDBACK_SLOT_TAG),
        contentAlignment = Alignment.TopCenter,
    ) {
        if (state.kind == HomeConnectionFeedbackKind.Hidden) return@Box

        val presentation = connectionFeedbackPresentation(state)
        Row(
            modifier = Modifier
                .widthIn(max = 760.dp)
                .fillMaxWidth()
                .height(HOME_CONNECTION_FEEDBACK_SLOT_HEIGHT_DP.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(colors.background.copy(alpha = 0.96f))
                .padding(horizontal = 18.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Icon(
                imageVector = presentation.icon,
                contentDescription = null,
                tint = colors.accent,
                modifier = Modifier.size(22.dp),
            )
            Column(Modifier.weight(1f)) {
                Text(
                    text = presentation.title,
                    color = colors.textPrimary,
                    style = MaterialTheme.typography.titleSmall,
                )
                Spacer(Modifier.height(3.dp))
                ConnectionFailureReason(
                    reason = state.reason ?: if (state.kind == HomeConnectionFeedbackKind.BackendFailure) stringResource(R.string.home_backend_fetch_failed) else presentation.detail,
                    modifier = Modifier.fillMaxWidth().height(32.dp),
                )
            }
        }
    }
}

private data class HomeConnectionFeedbackPresentation(
    val icon: ImageVector,
    val title: String,
    val detail: String,
)

@Composable
private fun connectionFeedbackPresentation(
    state: HomeConnectionFeedbackState,
): HomeConnectionFeedbackPresentation = when (state.kind) {
    HomeConnectionFeedbackKind.BackendFailure -> HomeConnectionFeedbackPresentation(
        icon = Icons.Default.CloudOff,
        title = stringResource(R.string.home_backend_connection_failed),
        detail = stringResource(R.string.home_backend_check_settings),
    )
    HomeConnectionFeedbackKind.Recovering -> HomeConnectionFeedbackPresentation(
        icon = Icons.Default.CloudOff,
        title = stringResource(R.string.home_backend_checking),
        detail = stringResource(R.string.home_backend_cached_refresh),
    )
    HomeConnectionFeedbackKind.Hidden -> error("Hidden feedback has no presentation")
}
