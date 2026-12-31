package moe.huggy.honorebi.ui.mobile

import android.content.pm.PackageManager
import android.os.Build
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.os.LocaleListCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.beeregg2001.komorebi.R
import com.beeregg2001.komorebi.data.BackgroundPlaybackMode
import com.beeregg2001.komorebi.data.ConnectionSource
import com.beeregg2001.komorebi.data.ConnectionSourcePolicy
import com.beeregg2001.komorebi.data.model.StreamQuality
import com.beeregg2001.komorebi.data.profile.UserProfile
import com.beeregg2001.komorebi.ui.main.NetworkConnectionStatus
import com.beeregg2001.komorebi.ui.main.NetworkTransport
import com.beeregg2001.komorebi.ui.theme.AppTheme
import com.beeregg2001.komorebi.ui.theme.KomorebiTheme
import com.beeregg2001.komorebi.viewmodel.SettingsViewModel
import moe.huggy.honorebi.ui.display.ExternalDisplayPrefs

@Composable
internal fun MobileSettings(
    settings: SettingsViewModel,
    profile: UserProfile,
    network: NetworkConnectionStatus,
    onOpenConnections: () -> Unit,
    onOpenHeaderProfiles: () -> Unit,
) {
    val theme = KomorebiTheme.theme
    val offlineMetered = LocalOfflineMeteredSetting.current
    val backend by settings.backendType.collectAsStateWithLifecycle()
    val isReady by settings.isSettingsInitialized.collectAsStateWithLifecycle()
    val konomiIp by settings.konomiIp.collectAsStateWithLifecycle()
    val konomiPort by settings.konomiPort.collectAsStateWithLifecycle()
    val edcbIp by settings.edcbIp.collectAsStateWithLifecycle()
    val edcbPort by settings.edcbPort.collectAsStateWithLifecycle()
    val epgStationIp by settings.epgStationIp.collectAsStateWithLifecycle()
    val epgStationPort by settings.epgStationPort.collectAsStateWithLifecycle()
    val mirakurunIp by settings.mirakurunIp.collectAsStateWithLifecycle()
    val mirakurunPort by settings.mirakurunPort.collectAsStateWithLifecycle()
    val accessConfig by settings.cloudflareAccessConfiguration.collectAsStateWithLifecycle()
    val features by settings.deepTvFeatureSettings.collectAsStateWithLifecycle()
    val availableQualities by settings.availableQualities.collectAsStateWithLifecycle()
    val liveQualityWifi by settings.liveQuality.collectAsStateWithLifecycle()
    val videoQualityWifi by settings.videoQuality.collectAsStateWithLifecycle()
    val liveQualityCellular by settings.liveQualityCellular.collectAsStateWithLifecycle()
    val videoQualityCellular by settings.videoQualityCellular.collectAsStateWithLifecycle()
    val liveSubtitleDefault by settings.liveSubtitleDefault.collectAsStateWithLifecycle()
    val videoSubtitleDefault by settings.videoSubtitleDefault.collectAsStateWithLifecycle()
    val commentDefaultDisplay by settings.commentDefaultDisplay.collectAsStateWithLifecycle()

    val context = LocalContext.current
    val pipSupported = remember(context) {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            context.packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)
    }
    val language = AppCompatDelegate.getApplicationLocales().toLanguageTags()
    val languages = listOf(
        "" to stringResource(R.string.setting_language_system),
        "ja" to "日本語",
        "en" to "English",
        "zh-CN" to "简体中文",
        "zh-TW" to "繁體中文",
    )
    val themes = remember {
        AppTheme.entries.filterNot {
            it in listOf(
                AppTheme.KOMOREBI_DAY,
                AppTheme.KOMOREBI_NIGHT,
                AppTheme.KYLE_DAY,
                AppTheme.KYLE_NIGHT,
            )
        }
    }

    val isEpgStation = backend == ConnectionSource.EPGSTATION.backend
    val qualityList = if (isEpgStation) availableQualities else availableQualities.ifEmpty { StreamQuality.DEFAULT_QUALITIES }
    val qualityOptions = remember(qualityList) { qualityList.map { it.value to it.label } }
    val videoOptions = if (isEpgStation) listOf("direct" to stringResource(R.string.player_quality_direct)) else qualityOptions
    fun qualityLabel(options: List<Pair<String, String>>, value: String): String =
        options.firstOrNull { it.first == value }?.second
            ?: if (isEpgStation) options.firstOrNull()?.second.orEmpty() else value

    var qualityTab by rememberSaveable { mutableIntStateOf(if (network.transport == NetworkTransport.CELLULAR) 1 else 0) }
    val netIcon = when {
        !network.isAvailable -> Icons.Outlined.WifiOff
        network.transport == NetworkTransport.WIFI -> Icons.Outlined.Wifi
        network.transport == NetworkTransport.CELLULAR -> Icons.Outlined.CellTower
        network.transport == NetworkTransport.ETHERNET -> Icons.Outlined.SettingsEthernet
        else -> Icons.Outlined.Wifi
    }
    val netName = localizedNetworkName(network)
    val netStatusText = if (network.isAvailable) {
        stringResource(R.string.mobile_network_status_connected, netName)
    } else {
        netName
    }

    val connectionSummary = run {
        if (!isReady) {
            stringResource(R.string.appstrings_settings_value_unset)
        } else {
            val activeSource = ConnectionSource.entries.firstOrNull { it.backend == backend }
            val endpoint = when (backend) {
                ConnectionSource.KONOMITV.backend -> ConnectionSourcePolicy.sourceEndpointLabel(konomiIp, konomiPort)
                ConnectionSource.EDCB.backend -> ConnectionSourcePolicy.sourceEndpointLabel(edcbIp, edcbPort)
                ConnectionSource.EPGSTATION.backend -> ConnectionSourcePolicy.sourceEndpointLabel(epgStationIp, epgStationPort)
                ConnectionSource.MIRAKURUN.backend -> ConnectionSourcePolicy.sourceEndpointLabel(mirakurunIp, mirakurunPort)
                else -> ""
            }
            val label = activeSource?.label ?: backend
            if (endpoint.isNotBlank()) "$label · $endpoint" else label
        }
    }
    val headerProfilesSettings = accessConfig.headerProfiles?.settings
    val headerProfileCount = headerProfilesSettings?.profiles?.size ?: 0
    val headerAssignedCount = headerProfilesSettings?.assignments?.size ?: 0
    val headerSummary = when {
        headerProfileCount == 0 -> stringResource(R.string.appstrings_settings_value_unset)
        headerAssignedCount > 0 -> stringResource(R.string.mobile_header_profiles_summary, headerProfileCount, headerAssignedCount)
        else -> stringResource(R.string.mobile_header_profiles_count, headerProfileCount)
    }

    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(
            modifier = Modifier
                .widthIn(max = 680.dp)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            if (profile.isGuest) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(
                            Icons.Outlined.Lock,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.size(20.dp),
                        )
                        Text(
                            stringResource(R.string.profile_guest_settings_readonly),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                        )
                    }
                }
            }

            // Section 1: Connections & Accounts
            if (profile.isOwner || !profile.isGuest) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    MobileSectionLabel(stringResource(R.string.mobile_settings_section_connection))
                    MobileGroupedCard {
                        if (profile.isOwner) {
                            MobileGroupedNavRow(
                                icon = Icons.Outlined.Dns,
                                label = stringResource(R.string.mobile_connection_title),
                                supporting = connectionSummary,
                                onClick = onOpenConnections,
                            )
                            MobileCardDivider()
                            MobileGroupedNavRow(
                                icon = Icons.Outlined.VpnKey,
                                label = stringResource(R.string.mobile_header_profiles_title),
                                supporting = headerSummary,
                                onClick = onOpenHeaderProfiles,
                            )
                        }
                        if (!profile.isGuest) {
                            if (profile.isOwner) MobileCardDivider()
                            MobileAccountRows(
                                settings = settings,
                                profile = profile,
                                onConfigureServer = onOpenConnections,
                            )
                        }
                    }
                }
            }

            // Section 2: Quality & Network
            if (!profile.isGuest || offlineMetered != null) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    MobileSectionLabel(stringResource(R.string.mobile_settings_section_quality))
                    MobileGroupedCard {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Icon(
                                netIcon,
                                contentDescription = null,
                                tint = if (network.isAvailable) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(22.dp),
                            )
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    netStatusText,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                Text(
                                    stringResource(R.string.mobile_settings_quality_hint),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        if (!profile.isGuest) {
                            MobileCardDivider()
                            SingleChoiceSegmentedButtonRow(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 10.dp),
                            ) {
                                val tabs = listOf(
                                    stringResource(R.string.mobile_settings_quality_tab_wifi),
                                    stringResource(R.string.mobile_settings_quality_tab_cellular),
                                )
                                tabs.forEachIndexed { index, label ->
                                    SegmentedButton(
                                        selected = qualityTab == index,
                                        onClick = { qualityTab = index },
                                        shape = SegmentedButtonDefaults.itemShape(index = index, count = tabs.size),
                                        label = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                    )
                                }
                            }
                            if (qualityTab == 0) {
                                MobileOptionRow(
                                    title = stringResource(R.string.mobile_settings_live_quality),
                                    current = qualityLabel(qualityOptions, liveQualityWifi),
                                    options = qualityOptions,
                                    onSelect = settings::updateLiveQuality,
                                )
                                MobileCardDivider()
                                MobileOptionRow(
                                    title = stringResource(R.string.mobile_settings_video_quality),
                                    current = qualityLabel(videoOptions, videoQualityWifi),
                                    options = videoOptions,
                                    onSelect = settings::updateVideoQuality,
                                )
                            } else {
                                MobileOptionRow(
                                    title = stringResource(R.string.mobile_settings_live_quality),
                                    current = qualityLabel(qualityOptions, liveQualityCellular),
                                    options = qualityOptions,
                                    onSelect = settings::updateLiveQualityCellular,
                                )
                                MobileCardDivider()
                                MobileOptionRow(
                                    title = stringResource(R.string.mobile_settings_video_quality),
                                    current = qualityLabel(videoOptions, videoQualityCellular),
                                    options = videoOptions,
                                    onSelect = settings::updateVideoQualityCellular,
                                )
                            }
                        }
                        if (offlineMetered != null) {
                            MobileCardDivider()
                            MobileSwitchRow(
                                title = stringResource(R.string.mobile_offline_allow_metered),
                                checked = offlineMetered.first,
                                onCheckedChange = offlineMetered.second,
                            )
                        }
                    }
                }
            }

            // Section 3: Playback, Subtitles & Comments
            if (!profile.isGuest || Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    MobileSectionLabel(stringResource(R.string.mobile_settings_section_playback))
                    MobileGroupedCard {
                        var hasPrevious = false
                        if (!profile.isGuest) {
                            MobileSwitchRow(
                                title = stringResource(R.string.mobile_settings_live_subtitle),
                                checked = liveSubtitleDefault == "ON",
                                onCheckedChange = { settings.updateLiveSubtitleDefault(if (it) "ON" else "OFF") },
                            )
                            MobileCardDivider()
                            MobileSwitchRow(
                                title = stringResource(R.string.mobile_settings_video_subtitle),
                                checked = videoSubtitleDefault == "ON",
                                onCheckedChange = { settings.updateVideoSubtitleDefault(if (it) "ON" else "OFF") },
                            )
                            MobileCardDivider()
                            MobileSwitchRow(
                                title = stringResource(R.string.mobile_settings_comment_default),
                                checked = commentDefaultDisplay == "ON",
                                onCheckedChange = { settings.updateCommentDefaultDisplay(if (it) "ON" else "OFF") },
                            )
                            MobileCardDivider()
                            val modes = BackgroundPlaybackMode.entries.filter { pipSupported || it != BackgroundPlaybackMode.PIP }
                            val currentMode = features.backgroundPlaybackMode.takeIf { it in modes } ?: BackgroundPlaybackMode.OFF
                            MobileOptionRow(
                                title = stringResource(R.string.setting_text_281da7dce794),
                                current = stringResource(currentMode.labelRes),
                                options = modes.map { it.name to stringResource(it.labelRes) },
                                onSelect = { settings.setBackgroundPlaybackMode(BackgroundPlaybackMode.valueOf(it)) },
                            )
                            hasPrevious = true
                        }
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                            if (hasPrevious) MobileCardDivider()
                            var autoExternalTv by remember { mutableStateOf(ExternalDisplayPrefs.isAutoLaunch(context)) }
                            MobileSwitchRow(
                                title = stringResource(R.string.mobile_output_auto_launch_setting),
                                checked = autoExternalTv,
                                onCheckedChange = { enabled ->
                                    autoExternalTv = enabled
                                    ExternalDisplayPrefs.setAutoLaunch(context, enabled)
                                },
                            )
                        }
                    }
                }
            }

            // Section 4: Display & General
            if (!profile.isGuest) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    MobileSectionLabel(stringResource(R.string.mobile_settings_section_general))
                    MobileGroupedCard {
                        MobileOptionRow(
                            icon = Icons.Outlined.Palette,
                            title = stringResource(R.string.appstrings_settings_item_app_theme),
                            current = stringResource(theme.label),
                            options = themes.map { it.name to stringResource(it.label) },
                            onSelect = settings::updateAppTheme,
                        )
                        MobileCardDivider()
                        MobileOptionRow(
                            icon = Icons.Outlined.Language,
                            title = stringResource(R.string.setting_language),
                            current = languages.firstOrNull { it.first == language }?.second ?: languages.first().second,
                            options = languages,
                            onSelect = { AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(it)) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun MobileSwitchRow(
    title: String,
    checked: Boolean,
    supporting: String? = null,
    enabled: Boolean = true,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled) { onCheckedChange(!checked) }
            .heightIn(min = 54.dp)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                title,
                style = MaterialTheme.typography.bodyLarge,
                color = if (enabled) MaterialTheme.colorScheme.onSurface
                    else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f),
            )
            if (!supporting.isNullOrBlank()) {
                Text(
                    supporting,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Switch(
            checked = checked,
            enabled = enabled,
            onCheckedChange = onCheckedChange,
        )
    }
}

@Composable
internal fun MobileOptionRow(
    title: String,
    current: String,
    options: List<Pair<String, String>>,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    onSelect: (String) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(enabled = enabled) { expanded = true }
                .heightIn(min = 54.dp)
                .padding(horizontal = 16.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            if (icon != null) {
                Icon(
                    icon,
                    contentDescription = null,
                    modifier = Modifier.size(22.dp),
                    tint = if (enabled) MaterialTheme.colorScheme.onSurfaceVariant
                        else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f),
                )
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    title,
                    style = MaterialTheme.typography.bodyLarge,
                    color = if (enabled) MaterialTheme.colorScheme.onSurface
                        else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    current,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Icon(
                Icons.Outlined.UnfoldMore,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f),
            )
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            options.forEach { (key, label) ->
                DropdownMenuItem(
                    text = { Text(label) },
                    trailingIcon = {
                        if (label == current) {
                            Icon(Icons.Outlined.Check, contentDescription = null)
                        }
                    },
                    onClick = {
                        expanded = false
                        onSelect(key)
                    },
                )
            }
        }
    }
}
