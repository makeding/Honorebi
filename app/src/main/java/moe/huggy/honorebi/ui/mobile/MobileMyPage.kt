package moe.huggy.honorebi.ui.mobile

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.beeregg2001.komorebi.BuildConfig
import com.beeregg2001.komorebi.R
import com.beeregg2001.komorebi.data.ConnectionSource
import com.beeregg2001.komorebi.data.profile.UserProfile
import com.beeregg2001.komorebi.ui.main.NetworkConnectionStatus
import com.beeregg2001.komorebi.ui.main.NetworkTransport
import com.beeregg2001.komorebi.util.UpdateState
import com.beeregg2001.komorebi.viewmodel.SettingsViewModel
import moe.huggy.honorebi.data.BackendCapabilities
import moe.huggy.honorebi.ui.display.LocalOpenExternalDisplay

@Composable
internal fun MobileMyPage(
    capabilities: BackendCapabilities,
    settings: SettingsViewModel,
    profile: UserProfile,
    network: NetworkConnectionStatus,
    offlineSavedCount: Int,
    select: (MobileDestination) -> Unit,
) {
    val switchProfile = LocalSwitchProfile.current
    val openDisplay = LocalOpenExternalDisplay.current
    val offlineActiveCount = LocalOfflineActiveCount.current
    val backend by settings.backendType.collectAsStateWithLifecycle()
    val updateState by settings.updateState.collectAsStateWithLifecycle()
    val backendLabel = when {
        backend == ConnectionSource.EPGSTATION.backend -> ConnectionSource.EPGSTATION.label
        capabilities.honomi -> "HonomiTV"
        capabilities.primary -> ConnectionSource.entries.firstOrNull { it.backend == backend }?.label ?: backend
        else -> stringResource(R.string.appstrings_settings_value_unset)
    }
    val networkLabel = localizedNetworkName(network)
    val avatarColor = avatarColorFor(profile)
    val initial = profile.name.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "?"
    val hasUpdate = updateState is UpdateState.UpdateAvailable

    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(
            modifier = Modifier
                .widthIn(max = 680.dp)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            // Profile summary card
            Surface(
                onClick = { switchProfile?.invoke() ?: select(MobileDestination.SETTINGS) },
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(54.dp)
                            .clip(CircleShape)
                            .background(if (profile.isGuest) MaterialTheme.colorScheme.surfaceVariant else avatarColor),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (profile.isGuest) {
                            Icon(
                                Icons.Outlined.PersonOutline,
                                contentDescription = null,
                                modifier = Modifier.size(28.dp),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        } else {
                            Text(
                                initial,
                                style = MaterialTheme.typography.headlineSmall,
                                fontWeight = FontWeight.Bold,
                                color = Color.White,
                            )
                        }
                    }
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(3.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                profile.name,
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false),
                            )
                            if (profile.isOwner || profile.isGuest) {
                                Surface(
                                    shape = RoundedCornerShape(4.dp),
                                    color = if (profile.isOwner) MaterialTheme.colorScheme.secondary
                                        else MaterialTheme.colorScheme.tertiaryContainer,
                                ) {
                                    Text(
                                        stringResource(if (profile.isOwner) R.string.profile_badge_owner else R.string.profile_guest_name),
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = if (profile.isOwner) MaterialTheme.colorScheme.onSecondary
                                            else MaterialTheme.colorScheme.onTertiaryContainer,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                    )
                                }
                            }
                        }
                        Text(
                            "$backendLabel · $networkLabel",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (switchProfile != null) {
                        Icon(
                            Icons.Outlined.SwapHoriz,
                            contentDescription = stringResource(R.string.profile_settings_switch),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            // Features & Tools group
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                MobileSectionLabel(stringResource(R.string.mobile_mypage_section_features))
                MobileGroupedCard {
                    val items = buildList<@Composable () -> Unit> {
                        add {
                            MobileGroupedNavRow(
                                icon = Icons.Outlined.Download,
                                label = stringResource(R.string.mobile_offline_download),
                                supporting = if (offlineSavedCount > 0) "$offlineSavedCount" else null,
                                badgeCount = offlineActiveCount,
                                onClick = { select(MobileDestination.OFFLINE) },
                            )
                        }
                        if (capabilities.guide) {
                            add {
                                MobileGroupedNavRow(
                                    icon = Icons.Outlined.CalendarMonth,
                                    label = stringResource(R.string.home_tab_epg),
                                    onClick = { select(MobileDestination.GUIDE) },
                                )
                            }
                        }
                        if (capabilities.library || !profile.isGuest) {
                            add {
                                MobileGroupedNavRow(
                                    icon = Icons.Outlined.Folder,
                                    label = stringResource(R.string.mobile_library),
                                    supporting = stringResource(R.string.mobile_mypage_library_summary),
                                    onClick = { select(MobileDestination.LIBRARY) },
                                )
                            }
                        }
                        if (capabilities.honomi) {
                            add {
                                MobileGroupedNavRow(
                                    icon = Icons.Outlined.Cast,
                                    label = stringResource(R.string.mobile_remote),
                                    onClick = { select(MobileDestination.REMOTE) },
                                )
                            }
                        }
                        if (openDisplay != null) {
                            add {
                                MobileGroupedNavRow(
                                    icon = Icons.Outlined.Tv,
                                    label = stringResource(R.string.output_start),
                                    accent = true,
                                    onClick = openDisplay,
                                )
                            }
                        }
                    }
                    items.forEachIndexed { index, row ->
                        if (index > 0) MobileCardDivider()
                        row()
                    }
                }
            }

            // App group (Settings + single About entry)
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                MobileSectionLabel(stringResource(R.string.mobile_mypage_section_app))
                MobileGroupedCard {
                    MobileGroupedNavRow(
                        icon = Icons.Outlined.Settings,
                        label = stringResource(R.string.appstrings_settings_title),
                        supporting = stringResource(R.string.mobile_mypage_settings_summary),
                        onClick = { select(MobileDestination.SETTINGS) },
                    )
                    MobileCardDivider()
                    MobileGroupedNavRow(
                        icon = Icons.Outlined.Info,
                        label = stringResource(R.string.appstrings_settings_category_app_info),
                        supporting = if (hasUpdate) {
                            "v${BuildConfig.VERSION_NAME} · ${stringResource(R.string.setting_text_a0388a116647)}"
                        } else {
                            "v${BuildConfig.VERSION_NAME}"
                        },
                        supportingHighlight = hasUpdate,
                        iconHighlight = hasUpdate,
                        onClick = { select(MobileDestination.ABOUT) },
                    )
                }
            }
        }
    }
}

@Composable
internal fun localizedNetworkName(network: NetworkConnectionStatus): String = when {
    !network.isAvailable -> stringResource(R.string.mobile_network_offline)
    network.transport == NetworkTransport.WIFI -> stringResource(R.string.mobile_network_wifi)
    network.transport == NetworkTransport.CELLULAR -> stringResource(R.string.mobile_network_cellular)
    network.transport == NetworkTransport.ETHERNET -> stringResource(R.string.mobile_network_ethernet)
    else -> stringResource(R.string.mobile_network_online)
}

@Composable
internal fun MobileSectionLabel(title: String, modifier: Modifier = Modifier) {
    Text(
        text = title,
        style = MaterialTheme.typography.labelLarge,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.primary,
        modifier = modifier.padding(horizontal = 4.dp),
    )
}

@Composable
internal fun MobileGroupedCard(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.fillMaxWidth(), content = content)
    }
}

@Composable
internal fun MobileCardDivider() {
    HorizontalDivider(
        modifier = Modifier.padding(horizontal = 16.dp),
        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f),
    )
}

@Composable
internal fun MobileGroupedNavRow(
    icon: ImageVector,
    label: String,
    supporting: String? = null,
    badgeCount: Int = 0,
    accent: Boolean = false,
    iconHighlight: Boolean = accent,
    supportingHighlight: Boolean = false,
    enabled: Boolean = true,
    trailing: (@Composable () -> Unit)? = null,
    onClick: () -> Unit,
) {
    val labelTint = when {
        !enabled -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f)
        accent -> MaterialTheme.colorScheme.primary
        else -> MaterialTheme.colorScheme.onSurface
    }
    val iconTint = when {
        !enabled -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)
        iconHighlight -> MaterialTheme.colorScheme.primary
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled, onClick = onClick)
            .heightIn(min = 54.dp)
            .padding(horizontal = 16.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        if (badgeCount > 0) {
            BadgedBox(badge = { Badge { Text(badgeCount.toString()) } }) {
                Icon(icon, contentDescription = null, modifier = Modifier.size(22.dp), tint = iconTint)
            }
        } else {
            Icon(icon, contentDescription = null, modifier = Modifier.size(22.dp), tint = iconTint)
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                label,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = if (accent) FontWeight.SemiBold else FontWeight.Medium,
                color = labelTint,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!supporting.isNullOrBlank()) {
                Text(
                    supporting,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (supportingHighlight) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (trailing != null) {
            trailing()
        } else {
            Icon(
                Icons.Outlined.ChevronRight,
                contentDescription = null,
                modifier = Modifier.size(20.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f),
            )
        }
    }
}
