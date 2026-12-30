package moe.huggy.honorebi.ui.mobile

import androidx.compose.foundation.background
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
        capabilities.primary -> backend
        else -> stringResource(R.string.appstrings_settings_value_unset)
    }
    val networkLabel = when {
        !network.isAvailable -> "オフライン"
        network.transport == NetworkTransport.WIFI -> "Wi-Fi"
        network.transport == NetworkTransport.CELLULAR -> "モバイル回線"
        network.transport == NetworkTransport.ETHERNET -> "有線 LAN"
        else -> "オンライン"
    }
    val avatarColor = avatarColorFor(profile)
    val initial = profile.name.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "?"

    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(
            modifier = Modifier
                .widthIn(max = 680.dp)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            // Profile card (mirrors HonomiTV MyPage.vue .account)
            Surface(
                onClick = { switchProfile?.invoke() ?: select(MobileDestination.SETTINGS) },
                shape = RoundedCornerShape(8.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(58.dp)
                            .clip(CircleShape)
                            .background(if (profile.isGuest) MaterialTheme.colorScheme.surfaceVariant else avatarColor),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (profile.isGuest) {
                            Icon(
                                Icons.Outlined.PersonOutline,
                                contentDescription = null,
                                modifier = Modifier.size(30.dp),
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

            // Primary Settings button right below account card (mirrors MyPage.vue)
            MyPageNavRow(
                icon = Icons.Outlined.Settings,
                label = stringResource(R.string.appstrings_settings_title),
                onClick = { select(MobileDestination.SETTINGS) },
            )

            Spacer(Modifier.height(6.dp))

            // Secondary navigation group (Offline, Home, Guide, Library, Remote)
            MyPageNavRow(
                icon = Icons.Outlined.Download,
                label = stringResource(R.string.mobile_offline_download),
                supporting = if (offlineSavedCount > 0) "$offlineSavedCount" else null,
                badgeCount = offlineActiveCount,
                onClick = { select(MobileDestination.OFFLINE) },
            )
            if (capabilities.guide) {
                MyPageNavRow(
                    icon = Icons.Outlined.CalendarMonth,
                    label = stringResource(R.string.home_tab_epg),
                    onClick = { select(MobileDestination.GUIDE) },
                )
            }
            if (capabilities.library || !profile.isGuest) {
                MyPageNavRow(
                    icon = Icons.Outlined.Folder,
                    label = stringResource(R.string.mobile_library),
                    supporting = stringResource(R.string.mobile_mypage_library_summary),
                    onClick = { select(MobileDestination.LIBRARY) },
                )
            }
            if (capabilities.honomi) {
                MyPageNavRow(
                    icon = Icons.Outlined.Cast,
                    label = stringResource(R.string.mobile_remote),
                    onClick = { select(MobileDestination.REMOTE) },
                )
            }

            if (openDisplay != null) {
                Spacer(Modifier.height(6.dp))
                MyPageNavRow(
                    icon = Icons.Outlined.Tv,
                    label = stringResource(R.string.output_start),
                    accent = true,
                    onClick = openDisplay,
                )
            }

            Spacer(Modifier.height(6.dp))

            // Version / About row (mirrors MyPage.vue .settings-navigation__button--version)
            val hasUpdate = updateState is UpdateState.UpdateAvailable
            Surface(
                onClick = { select(MobileDestination.ABOUT) },
                shape = RoundedCornerShape(8.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    Icon(
                        Icons.Outlined.Info,
                        contentDescription = null,
                        modifier = Modifier.size(24.dp),
                        tint = if (hasUpdate) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Column(Modifier.weight(1f)) {
                        Text(
                            stringResource(R.string.appstrings_settings_category_app_info),
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            if (hasUpdate) {
                                "v${BuildConfig.VERSION_NAME} · ${stringResource(R.string.setting_text_a0388a116647)}"
                            } else {
                                "version ${BuildConfig.VERSION_NAME}"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = if (hasUpdate) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Icon(
                        Icons.Outlined.ChevronRight,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                    )
                }
            }
        }
    }
}

@Composable
private fun MyPageNavRow(
    icon: ImageVector,
    label: String,
    supporting: String? = null,
    badgeCount: Int = 0,
    accent: Boolean = false,
    onClick: () -> Unit,
) {
    val contentTint = if (accent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().heightIn(min = 54.dp).padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            if (badgeCount > 0) {
                BadgedBox(badge = { Badge { Text(badgeCount.toString()) } }) {
                    Icon(icon, contentDescription = null, modifier = Modifier.size(24.dp), tint = contentTint)
                }
            } else {
                Icon(icon, contentDescription = null, modifier = Modifier.size(24.dp), tint = contentTint)
            }
            Column(Modifier.weight(1f)) {
                Text(
                    label,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = if (accent) FontWeight.SemiBold else FontWeight.Medium,
                    color = contentTint,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (!supporting.isNullOrBlank()) {
                    Text(
                        supporting,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Icon(
                Icons.Outlined.ChevronRight,
                contentDescription = null,
                modifier = Modifier.size(20.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
            )
        }
    }
}
