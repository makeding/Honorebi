package moe.huggy.honorebi.ui.mobile

import android.content.pm.PackageManager
import android.os.Build
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CellTower
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.SettingsEthernet
import androidx.compose.material.icons.outlined.Wifi
import androidx.compose.material.icons.outlined.WifiOff
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.os.LocaleListCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.beeregg2001.komorebi.BuildConfig
import com.beeregg2001.komorebi.R
import com.beeregg2001.komorebi.data.BackgroundPlaybackMode
import com.beeregg2001.komorebi.data.ConnectionSource
import com.beeregg2001.komorebi.data.ConnectionSourcePolicy
import com.beeregg2001.komorebi.data.ConnectionSourceSettings
import com.beeregg2001.komorebi.data.model.StreamQuality
import com.beeregg2001.komorebi.data.profile.UserProfile
import com.beeregg2001.komorebi.ui.main.NetworkConnectionStatus
import com.beeregg2001.komorebi.ui.main.NetworkTransport
import com.beeregg2001.komorebi.ui.theme.AppTheme
import com.beeregg2001.komorebi.ui.theme.KomorebiTheme
import com.beeregg2001.komorebi.viewmodel.SettingsViewModel
import kotlinx.coroutines.launch
import moe.huggy.honorebi.ui.display.ExternalDisplayPrefs

@Composable
internal fun MobileSettings(
    settings: SettingsViewModel,
    profile: UserProfile,
    network: NetworkConnectionStatus,
    onOpenAbout: () -> Unit,
    onSaved: () -> Unit,
) {
    val theme = KomorebiTheme.theme
    val offlineMetered = LocalOfflineMeteredSetting.current
    var editing by rememberSaveable { mutableStateOf<String?>(null) }
    val backend by settings.backendType.collectAsStateWithLifecycle()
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
        "ja" to "日本語", "en" to "English", "zh-CN" to "简体中文", "zh-TW" to "繁體中文",
    )
    val themes = AppTheme.entries.filterNot { it in listOf(
        AppTheme.KOMOREBI_DAY, AppTheme.KOMOREBI_NIGHT, AppTheme.KYLE_DAY, AppTheme.KYLE_NIGHT,
    ) }
    val isEpgStation = backend == ConnectionSource.EPGSTATION.backend
    val qualityList = if (isEpgStation) availableQualities else availableQualities.ifEmpty { StreamQuality.DEFAULT_QUALITIES }
    val qualityOptions = remember(qualityList) { qualityList.map { it.value to it.label } }
    val videoOptions = if (isEpgStation) listOf("direct" to stringResource(R.string.player_quality_direct)) else qualityOptions
    fun qualityLabel(options: List<Pair<String, String>>, value: String): String =
        options.firstOrNull { it.first == value }?.second
            ?: if (isEpgStation) options.firstOrNull()?.second.orEmpty() else value
    var qualityTab by rememberSaveable { mutableIntStateOf(if (network.transport == NetworkTransport.CELLULAR) 1 else 0) }
    val (netIcon, netLabel) = when {
        !network.isAvailable -> Icons.Outlined.WifiOff to "オフライン"
        network.transport == NetworkTransport.WIFI -> Icons.Outlined.Wifi to "Wi-Fi 接続中"
        network.transport == NetworkTransport.CELLULAR -> Icons.Outlined.CellTower to "モバイル回線接続中"
        network.transport == NetworkTransport.ETHERNET -> Icons.Outlined.SettingsEthernet to "有線 LAN 接続中"
        else -> Icons.Outlined.Wifi to "ネットワーク接続中"
    }
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(
            Modifier.widthIn(max = 680.dp).fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(profile.name, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
            if (offlineMetered != null) {
                ListItem(headlineContent = { Text(stringResource(R.string.mobile_offline_allow_metered)) },
                    trailingContent = { Switch(checked = offlineMetered.first, onCheckedChange = offlineMetered.second) })
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                var autoExternalTv by remember { mutableStateOf(ExternalDisplayPrefs.isAutoLaunch(context)) }
                ListItem(
                    headlineContent = { Text(stringResource(R.string.mobile_output_auto_launch_setting)) },
                    trailingContent = {
                        Switch(
                            checked = autoExternalTv,
                            onCheckedChange = { enabled ->
                                autoExternalTv = enabled
                                ExternalDisplayPrefs.setAutoLaunch(context, enabled)
                            },
                        )
                    },
                )
            }
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
            ) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(netIcon, null, tint = if (network.isAvailable) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error)
                    Column(Modifier.weight(1f)) {
                        Text(netLabel, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                        Text(
                            "視聴開始時の画質は Wi-Fi / モバイル回線に応じて自動選択されます",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            if (profile.isOwner) {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.appstrings_settings_category_connection)) },
                    supportingContent = {
                        val ready by settings.isSettingsInitialized.collectAsStateWithLifecycle()
                        Text(when {
                            !ready -> stringResource(R.string.appstrings_settings_value_unset)
                            isEpgStation -> ConnectionSource.EPGSTATION.label
                            else -> backend
                        })
                    },
                    modifier = Modifier.clickable { editing = backend },
                )
                val epgStationIp by settings.epgStationIp.collectAsStateWithLifecycle()
                val epgStationPort by settings.epgStationPort.collectAsStateWithLifecycle()
                ListItem(
                    headlineContent = { Text(ConnectionSource.EPGSTATION.label) },
                    supportingContent = {
                        val endpoint = ConnectionSourcePolicy.sourceEndpointLabel(epgStationIp, epgStationPort)
                        Text(endpoint.ifBlank { stringResource(R.string.appstrings_settings_value_unset) })
                    },
                    modifier = Modifier.clickable { editing = ConnectionSource.EPGSTATION.backend },
                )
            }
            if (profile.isGuest) {
                Text(stringResource(R.string.profile_guest_settings_readonly))
            } else {
                MobileAccounts(settings, profile) { editing = ConnectionSource.KONOMITV.backend }
                HorizontalDivider(Modifier.padding(vertical = 4.dp))
                Text("画質", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)
                ChoiceStrip(listOf("Wi-Fi 時", "モバイル回線時"), qualityTab) { qualityTab = it }
                if (qualityTab == 0) {
                    OptionMenu(
                        "ライブのデフォルト画質 (Wi-Fi)",
                        qualityLabel(qualityOptions, liveQualityWifi),
                        qualityOptions,
                        settings::updateLiveQuality,
                    )
                    OptionMenu(
                        "録画のデフォルト画質 (Wi-Fi)",
                        qualityLabel(videoOptions, videoQualityWifi),
                        videoOptions,
                        settings::updateVideoQuality,
                    )
                } else {
                    OptionMenu(
                        "ライブのデフォルト画質 (モバイル回線)",
                        qualityLabel(qualityOptions, liveQualityCellular),
                        qualityOptions,
                        settings::updateLiveQualityCellular,
                    )
                    OptionMenu(
                        "録画のデフォルト画質 (モバイル回線)",
                        qualityLabel(videoOptions, videoQualityCellular),
                        videoOptions,
                        settings::updateVideoQualityCellular,
                    )
                }
                HorizontalDivider(Modifier.padding(vertical = 4.dp))
                Text("再生・字幕・コメント", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)
                ToggleRow("ライブ字幕をデフォルトで表示", liveSubtitleDefault == "ON") {
                    settings.updateLiveSubtitleDefault(if (it) "ON" else "OFF")
                }
                ToggleRow("録画字幕をデフォルトで表示", videoSubtitleDefault == "ON") {
                    settings.updateVideoSubtitleDefault(if (it) "ON" else "OFF")
                }
                ToggleRow("コメントをデフォルトで表示", commentDefaultDisplay == "ON") {
                    settings.updateCommentDefaultDisplay(if (it) "ON" else "OFF")
                }
                val modes = BackgroundPlaybackMode.entries.filter { pipSupported || it != BackgroundPlaybackMode.PIP }
                val current = features.backgroundPlaybackMode.takeIf { it in modes } ?: BackgroundPlaybackMode.OFF
                OptionMenu(
                    stringResource(R.string.setting_text_281da7dce794), stringResource(current.labelRes),
                    modes.map { it.name to stringResource(it.labelRes) },
                ) { settings.setBackgroundPlaybackMode(BackgroundPlaybackMode.valueOf(it)) }
                HorizontalDivider(Modifier.padding(vertical = 4.dp))
                Text("表示・一般", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)
                OptionMenu(
                    stringResource(R.string.appstrings_settings_item_app_theme), stringResource(theme.label),
                    themes.map { it.name to stringResource(it.label) }, settings::updateAppTheme,
                )
                OptionMenu(
                    stringResource(R.string.setting_language),
                    languages.firstOrNull { it.first == language }?.second ?: languages.first().second,
                    languages,
                ) { AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(it)) }
            }
            HorizontalDivider(Modifier.padding(vertical = 4.dp))
            ListItem(
                headlineContent = { Text(stringResource(R.string.appstrings_settings_category_app_info)) },
                supportingContent = { Text("Version ${BuildConfig.VERSION_NAME}") },
                trailingContent = { Icon(Icons.Outlined.ChevronRight, null) },
                modifier = Modifier.clickable(onClick = onOpenAbout),
            )
        }
    }
    editing?.takeIf { profile.isOwner }?.let { source ->
        NetworkSourceEditor(settings, source, onDismiss = { editing = null }, onSaved = {
            editing = null
            onSaved()
        })
    }
}

@Composable
private fun OptionMenu(
    title: String,
    current: String,
    options: List<Pair<String, String>>,
    onSelect: (String) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        ListItem(
            headlineContent = { Text(title) },
            supportingContent = { Text(current) },
            modifier = Modifier.clickable { expanded = true },
        )
        DropdownMenu(expanded, onDismissRequest = { expanded = false }) {
            options.forEach { (key, label) ->
                DropdownMenuItem(
                    text = { Text(label) },
                    trailingIcon = { if (label == current) Icon(Icons.Outlined.Check, null) },
                    onClick = { expanded = false; onSelect(key) },
                )
            }
        }
    }
}

@Composable
private fun NetworkSourceEditor(
    settings: SettingsViewModel,
    backend: String,
    onDismiss: () -> Unit,
    onSaved: () -> Unit,
) {
    var sources by remember { mutableStateOf<List<ConnectionSourceSettings>>(emptyList()) }
    var selected by remember { mutableStateOf(backend) }
    var error by remember { mutableStateOf<String?>(null) }
    var saving by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(settings) {
        sources = settings.networkSources()
        if (sources.none { it.id == selected }) selected = sources.first().id
    }
    val source = sources.firstOrNull { it.id == selected }
    fun change(updated: ConnectionSourceSettings) {
        sources = sources.map { if (it.id == updated.id) updated else it }
        error = null
    }
    AlertDialog(
        onDismissRequest = { if (!saving) onDismiss() },
        title = { Text(stringResource(R.string.appstrings_settings_category_connection)) },
        text = {
            if (source == null) CircularProgressIndicator() else Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                OptionMenu(
                    stringResource(R.string.setting_text_38c8f72777e6), source.label,
                    sources.map { it.id to it.label },
                ) { selected = it; error = null }
                if (source.id == ConnectionSource.KONOMITV.backend && !saving) {
                    MobileServerDiscovery("HONOMITV") { server ->
                        change(source.copy(host = server.address, port = server.port.toString()))
                    }
                }
                OutlinedTextField(
                    source.host, { change(source.copy(host = it)) }, singleLine = true,
                    enabled = !saving, label = { Text(stringResource(R.string.appstrings_settings_item_address)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                )
                OutlinedTextField(
                    source.port, { change(source.copy(port = it)) }, singleLine = true,
                    enabled = !saving, label = { Text(stringResource(R.string.appstrings_settings_item_port)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                )
                source.httpPort?.let { httpPort ->
                    OutlinedTextField(
                        httpPort, { change(source.copy(httpPort = it)) }, singleLine = true, enabled = !saving,
                        label = { Text("HTTP / HTTPS") },
                    )
                }
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            TextButton(enabled = !saving && source != null && source.host.isNotBlank(), onClick = {
                if (source != null) scope.launch {
                    saving = true
                    try {
                        settings.saveNetworkSource(source)
                        onSaved()
                    } catch (invalid: IllegalArgumentException) {
                        error = invalid.message
                    } finally {
                        saving = false
                    }
                }
            }) { Text(stringResource(R.string.components_save)) }
        },
        dismissButton = {
            TextButton(enabled = !saving, onClick = onDismiss) { Text(stringResource(R.string.components_cancel)) }
        },
    )
}
