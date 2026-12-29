package moe.huggy.honorebi.ui.mobile

import android.content.pm.PackageManager
import android.os.Build
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.os.LocaleListCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.beeregg2001.komorebi.R
import com.beeregg2001.komorebi.data.BackgroundPlaybackMode
import com.beeregg2001.komorebi.data.ConnectionSource
import com.beeregg2001.komorebi.data.ConnectionSourceSettings
import com.beeregg2001.komorebi.data.profile.UserProfile
import com.beeregg2001.komorebi.ui.theme.AppTheme
import com.beeregg2001.komorebi.ui.theme.KomorebiTheme
import com.beeregg2001.komorebi.viewmodel.SettingsViewModel
import kotlinx.coroutines.launch

@Composable
internal fun MobileSettings(
    settings: SettingsViewModel,
    profile: UserProfile,
    onSaved: () -> Unit,
) {
    val theme = KomorebiTheme.theme
    var editing by rememberSaveable { mutableStateOf<String?>(null) }
    val backend by settings.backendType.collectAsStateWithLifecycle()
    val features by settings.deepTvFeatureSettings.collectAsStateWithLifecycle()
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
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(
            Modifier.widthIn(max = 680.dp).fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(stringResource(R.string.appstrings_settings_title), style = MaterialTheme.typography.headlineMedium)
            Text(profile.name, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
            if (profile.isOwner) {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.appstrings_settings_category_connection)) },
                    supportingContent = {
                        val ready by settings.isSettingsInitialized.collectAsStateWithLifecycle()
                        Text(if (ready) backend else stringResource(R.string.appstrings_settings_value_unset))
                    },
                    modifier = Modifier.clickable { editing = backend },
                )
            }
            if (profile.isGuest) {
                Text(stringResource(R.string.profile_guest_settings_readonly))
            } else {
                MobileAccounts(settings, profile) { editing = ConnectionSource.KONOMITV.backend }
                val modes = BackgroundPlaybackMode.entries.filter { pipSupported || it != BackgroundPlaybackMode.PIP }
                val current = features.backgroundPlaybackMode.takeIf { it in modes } ?: BackgroundPlaybackMode.OFF
                OptionMenu(
                    stringResource(R.string.setting_text_281da7dce794), stringResource(current.labelRes),
                    modes.map { it.name to stringResource(it.labelRes) },
                ) { settings.setBackgroundPlaybackMode(BackgroundPlaybackMode.valueOf(it)) }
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
