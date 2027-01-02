package moe.huggy.honorebi.ui.mobile

import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Dvr
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import moe.huggy.honorebi.data.honolink.HonoLinkPlugin
import com.beeregg2001.komorebi.R
import com.beeregg2001.komorebi.data.ConnectionHeader
import com.beeregg2001.komorebi.data.ConnectionHeaderProfile
import com.beeregg2001.komorebi.data.ConnectionHeaderProfiles
import com.beeregg2001.komorebi.data.ConnectionSettingsSnapshot
import com.beeregg2001.komorebi.data.ConnectionSource
import com.beeregg2001.komorebi.data.ConnectionSourcePolicy
import com.beeregg2001.komorebi.data.ConnectionSourceSettings
import com.beeregg2001.komorebi.data.model.DeviceAuthRequest
import com.beeregg2001.komorebi.data.network.HeaderProfileBackends
import com.beeregg2001.komorebi.data.profile.UserProfile
import com.beeregg2001.komorebi.setup.DiscoveredServer
import com.beeregg2001.komorebi.setup.discoverServers
import com.beeregg2001.komorebi.ui.main.NetworkTransport
import com.beeregg2001.komorebi.ui.main.rememberNetworkConnectionStatus
import com.beeregg2001.komorebi.viewmodel.SettingsViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import moe.huggy.honorebi.data.honolink.LinkState
import moe.huggy.honorebi.ui.setting.recoveryActionRes
import java.util.UUID

@Composable
internal fun mobileServerIcon(id: String): ImageVector = when (id) {
    ConnectionSource.KONOMITV.backend -> ImageVector.vectorResource(R.drawable.ic_konomitv_logo)
    ConnectionSource.MIRAKURUN.backend -> ImageVector.vectorResource(R.drawable.ic_mirakurun_logo)
    HeaderProfileBackends.JELLYFIN -> ImageVector.vectorResource(R.drawable.ic_jellyfin_logo)
    ConnectionSource.EDCB.backend -> Icons.AutoMirrored.Outlined.Dvr
    else -> Icons.Outlined.Storage
}

private val HEADER_PROFILE_BACKEND_OPTIONS = listOf(
    HeaderProfileBackends.KONOMITV to "KonomiTV",
    HeaderProfileBackends.MIRAKURUN to "Mirakurun",
    HeaderProfileBackends.EDCB to "EDCB",
    HeaderProfileBackends.EPGSTATION to "EPGStation",
    HeaderProfileBackends.JELLYFIN to "Jellyfin",
)

@Composable
internal fun MobileConnectionSettingsScreen(
    settings: SettingsViewModel,
    profile: UserProfile,
    onOpenHeaderProfiles: () -> Unit,
    onOpenHonoLink: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val accessConfig by settings.cloudflareAccessConfiguration.collectAsStateWithLifecycle()
    val honomi by settings.honomiSession.collectAsStateWithLifecycle()
    val hasLink by HonoLinkPlugin.installed.collectAsStateWithLifecycle()
    val honoLinkState by settings.honoLinkState.collectAsStateWithLifecycle()
    val jellyfin by settings.jellyfinSettings.collectAsStateWithLifecycle()
    var snapshot by remember { mutableStateOf<ConnectionSettingsSnapshot?>(null) }
    var editingSource by remember { mutableStateOf<ConnectionSourceSettings?>(null) }
    var showLink by remember { mutableStateOf(false) }
    var pairingOpen by remember { mutableStateOf(false) }
    var logoutOpen by remember { mutableStateOf(false) }
    var jellyfinOpen by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(settings, jellyfin, honomi) {
        snapshot = settings.loadConnectionSettings()
    }

    fun persist(transform: (ConnectionSettingsSnapshot) -> ConnectionSettingsSnapshot, onSuccess: () -> Unit = {}) {
        scope.launch {
            saving = true
            error = null
            try {
                val latest = settings.loadConnectionSettings()
                snapshot = settings.saveConnectionSettings(transform(latest))
                Toast.makeText(context, context.getString(R.string.mobile_connection_saved), Toast.LENGTH_SHORT).show()
                onSuccess()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (e: IllegalArgumentException) {
                error = e.message
            } finally {
                saving = false
            }
        }
    }

    val current = snapshot
    if (!profile.isOwner) {
        Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
            Text(
                stringResource(R.string.profile_backend_shared_edit_owner_only),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        return
    }
    if (current == null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
        return
    }

    val configured = remember(current.sources) {
        val byId = current.sources.associateBy { it.id }
        val k = byId[ConnectionSource.KONOMITV.backend]
        val e = byId[ConnectionSource.EDCB.backend]
        val epg = byId[ConnectionSource.EPGSTATION.backend]
        val m = byId[ConnectionSource.MIRAKURUN.backend]
        ConnectionSourcePolicy.configured(
            k?.host.orEmpty(), k?.port ?: "7000",
            e?.host.orEmpty(), e?.port ?: "4510",
            epg?.host.orEmpty(), epg?.port ?: "8888",
            m?.host.orEmpty(), m?.port ?: "40772",
        )
    }

    val headerSettings = accessConfig.headerProfiles?.settings
    val headerCount = headerSettings?.profiles?.size ?: current.headerProfiles.profiles.size
    val assignedCount = headerSettings?.assignments?.size ?: current.headerProfiles.assignments.size
    val headerSummary = when {
        headerCount == 0 -> stringResource(R.string.appstrings_settings_value_unset)
        assignedCount > 0 -> stringResource(R.string.mobile_header_profiles_summary, headerCount, assignedCount)
        else -> stringResource(R.string.mobile_header_profiles_count, headerCount)
    }

    val preferredLiveOptions = listOf(
        "KONOMITV" to stringResource(R.string.mobile_connection_preferred_main),
        "EDCB" to ConnectionSource.EDCB.label,
        "MIRAKURUN" to ConnectionSource.MIRAKURUN.label,
    )
    val preferredLiveLabel = preferredLiveOptions.firstOrNull { it.first == current.preferredSource }?.second
        ?: preferredLiveOptions.first().second

    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(
            modifier = Modifier
                .widthIn(max = 680.dp)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            error?.let { err ->
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.errorContainer,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        err,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    )
                }
            }

            // Section 1: TV Servers
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                MobileSectionLabel(stringResource(R.string.mobile_initial_setup_tv_backends))
                MobileGroupedCard {
                    current.sources.forEachIndexed { index, source ->
                        if (index > 0) MobileCardDivider()
                        val endpoint = ConnectionSourcePolicy.sourceEndpointLabel(
                            source.host, source.port, honomi?.userName.takeIf { source.id == ConnectionSource.KONOMITV.backend },
                        )
                        val isConfigured = endpoint.isNotBlank()
                        val isMain = isConfigured && current.mainSystem == source.id
                        val detail = when {
                            !isConfigured -> stringResource(R.string.appstrings_settings_value_unset)
                            source.id == ConnectionSource.EDCB.backend && !source.httpPort.isNullOrBlank() ->
                                "$endpoint · HTTP ${source.httpPort}"
                            else -> endpoint
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable(enabled = !saving) { editingSource = source }
                                .heightIn(min = 56.dp)
                                .padding(horizontal = 16.dp, vertical = 11.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Icon(
                                imageVector = mobileServerIcon(source.id),
                                contentDescription = null,
                                tint = if (isMain) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(22.dp),
                            )
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Text(
                                        source.label.ifBlank { source.id },
                                        style = MaterialTheme.typography.bodyLarge,
                                        fontWeight = FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    if (isMain) {
                                        Surface(
                                            shape = RoundedCornerShape(4.dp),
                                            color = MaterialTheme.colorScheme.primaryContainer,
                                        ) {
                                            Text(
                                                stringResource(R.string.mobile_connection_active_badge),
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp),
                                            )
                                        }
                                    }
                                }
                                Text(
                                    detail,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Icon(
                                Icons.Outlined.ChevronRight,
                                contentDescription = null,
                                modifier = Modifier.size(20.dp),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f),
                            )
                        }
                    }
                }
            }

            // Section 2: Media Library (Jellyfin)
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                MobileSectionLabel(stringResource(R.string.mobile_initial_setup_media_library))
                MobileGroupedCard {
                    MobileGroupedNavRow(
                        icon = mobileServerIcon(HeaderProfileBackends.JELLYFIN),
                        label = stringResource(R.string.profile_service_jellyfin),
                        supporting = if (jellyfin.isConfigured) {
                            jellyfin.username + " · " + ConnectionSourcePolicy.jellyfinHostLabel(jellyfin.url)
                        } else {
                            stringResource(R.string.appstrings_settings_value_unset)
                        },
                        iconHighlight = jellyfin.isConfigured,
                        enabled = !saving,
                        onClick = { jellyfinOpen = true },
                    )
                }
            }

            // Section 3: Main System & Live Priority
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                MobileSectionLabel(stringResource(R.string.mobile_connection_advanced))
                MobileGroupedCard {
                    val mainOptions = configured.map { it.backend to it.label }
                    val mainLabel = mainOptions.firstOrNull { it.first == current.mainSystem }?.second
                        ?: stringResource(R.string.appstrings_settings_value_unset)
                    MobileOptionRow(
                        icon = Icons.Outlined.CheckCircle,
                        title = stringResource(R.string.mobile_connection_main_system),
                        current = mainLabel,
                        options = mainOptions,
                        enabled = !saving && configured.size > 1,
                        onSelect = { selected ->
                            if (selected != current.mainSystem) {
                                persist({ it.copy(mainSystem = selected) })
                            }
                        },
                    )
                    MobileCardDivider()
                    MobileOptionRow(
                        icon = Icons.Outlined.Stream,
                        title = stringResource(R.string.mobile_connection_preferred_live),
                        current = preferredLiveLabel,
                        options = preferredLiveOptions,
                        enabled = !saving && configured.isNotEmpty(),
                        onSelect = { selected ->
                            if (selected != current.preferredSource) {
                                persist({ it.copy(preferredSource = selected) })
                            }
                        },
                    )
                }
            }

            // Section 4: Advanced (HonoLink, Header Profiles, Trust self-signed SSL)
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                MobileSectionLabel(stringResource(R.string.mobile_connection_section_advanced))
                MobileGroupedCard {
                    val recovery = honoLinkState.recoveryActionRes()
                    val konomiPaired = honomi?.honoLink != null
                    val jellyfinPaired = jellyfin.isConfigured && jellyfin.url.endsWith(".jellyfin.honolink.invalid:8096")
                    val pairedCount = (if (konomiPaired) 1 else 0) + (if (jellyfinPaired) 1 else 0)
                    val honoLinkSupporting = when {
                        !hasLink -> stringResource(R.string.honolink_plugin_not_installed)
                        recovery != null -> stringResource(recovery)
                        honoLinkState == LinkState.Connected -> stringResource(R.string.honolink_status_connected)
                        pairedCount > 0 -> stringResource(R.string.mobile_honolink_paired_count, pairedCount)
                        else -> stringResource(R.string.honolink_summary)
                    }
                    MobileGroupedNavRow(
                        icon = ImageVector.vectorResource(R.drawable.ic_honolink_logo),
                        label = stringResource(R.string.mobile_honolink_title),
                        supporting = honoLinkSupporting,
                        iconHighlight = hasLink && recovery == null && (honoLinkState == LinkState.Connected || pairedCount > 0),
                        enabled = !saving,
                        onClick = onOpenHonoLink,
                    )
                    MobileCardDivider()
                    MobileGroupedNavRow(
                        icon = Icons.Outlined.VpnKey,
                        label = stringResource(R.string.mobile_header_profiles_title),
                        supporting = headerSummary,
                        enabled = !saving,
                        onClick = onOpenHeaderProfiles,
                    )
                    MobileCardDivider()
                    MobileSwitchRow(
                        title = stringResource(R.string.mobile_connection_trust_self_signed),
                        supporting = stringResource(R.string.mobile_connection_trust_self_signed_desc),
                        checked = current.trustLocalSelfSignedCerts,
                        enabled = !saving,
                        onCheckedChange = { enabled ->
                            val previous = current.trustLocalSelfSignedCerts
                            snapshot = current.copy(trustLocalSelfSignedCerts = enabled)
                            scope.launch {
                                try {
                                    settings.actions.setTrustLocalSelfSignedCerts(enabled)
                                } catch (cancelled: CancellationException) {
                                    throw cancelled
                                } catch (_: Exception) {
                                    snapshot = snapshot?.copy(trustLocalSelfSignedCerts = previous)
                                }
                            }
                        },
                    )
                }
            }
        }
        if (saving) {
            LinearProgressIndicator(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .height(2.dp),
            )
        }
    }

    editingSource?.let { source ->
        val canClear = configured.any { it.backend != source.id } || jellyfin.isConfigured
        ServerSourceEditDialog(
            source = source,
            honomiUserName = honomi?.userName,
            onHonomiAccount = {
                editingSource = null
                if (honomi != null) logoutOpen = true
                else if (hasLink) showLink = true
                else pairingOpen = true
            },
            edcbPlayMethod = current.edcbRecordPlayMethod,
            canClear = canClear && source.host.isNotBlank(),
            saving = saving,
            onDismiss = { if (!saving) editingSource = null },
            onSave = { updatedSource, updatedEdcbPlayMethod ->
                persist({ latest ->
                    val updatedSources = latest.sources.map { if (it.id == updatedSource.id) updatedSource else it }
                    val nextConfigured = ConnectionSourcePolicy.configured(
                        updatedSources.first { it.id == ConnectionSource.KONOMITV.backend }.host,
                        updatedSources.first { it.id == ConnectionSource.KONOMITV.backend }.port,
                        updatedSources.first { it.id == ConnectionSource.EDCB.backend }.host,
                        updatedSources.first { it.id == ConnectionSource.EDCB.backend }.port,
                        updatedSources.first { it.id == ConnectionSource.EPGSTATION.backend }.host,
                        updatedSources.first { it.id == ConnectionSource.EPGSTATION.backend }.port,
                        updatedSources.first { it.id == ConnectionSource.MIRAKURUN.backend }.host,
                        updatedSources.first { it.id == ConnectionSource.MIRAKURUN.backend }.port,
                    )
                    val nextMain = when {
                        updatedSource.host.isNotBlank() && nextConfigured.none { it.backend == latest.mainSystem } -> updatedSource.id
                        nextConfigured.any { it.backend == latest.mainSystem } -> latest.mainSystem
                        nextConfigured.isNotEmpty() -> nextConfigured.first().backend
                        else -> latest.mainSystem
                    }
                    latest.copy(
                        sources = updatedSources,
                        mainSystem = nextMain,
                        edcbRecordPlayMethod = updatedEdcbPlayMethod,
                    )
                }) { editingSource = null }
            },
        )
    }

    if (showLink) {
        val source = current.sources.first { it.id == ConnectionSource.KONOMITV.backend }
        val hasLocalKonomi = ConnectionSource.KONOMITV in configured && !source.host.endsWith(".honolink.invalid")
        moe.huggy.honorebi.ui.setting.HonoLinkDialog(
            settings = settings,
            tv = false,
            dismiss = { showLink = false },
            localSignIn = {
                showLink = false
                if (hasLocalKonomi) pairingOpen = true else editingSource = source
            },
        )
    }
    if (pairingOpen) HonomiPairing(settings) { pairingOpen = false }
    if (jellyfinOpen) JellyfinSignIn(settings, canEditUrl = true) { jellyfinOpen = false }
    if (logoutOpen) MobileHonomiLogout(settings) { logoutOpen = false }
}

@Composable
internal fun MobileHonomiLogout(settings: SettingsViewModel, dismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text(stringResource(R.string.setting_text_e552b9aaf4c6)) },
        confirmButton = {
            TextButton(onClick = { settings.logoutHonomi(); dismiss() }) {
                Text(stringResource(R.string.setting_text_33dedd9357ad))
            }
        },
        dismissButton = { TextButton(onClick = dismiss) { Text(stringResource(R.string.components_cancel)) } },
    )
}

@Composable
internal fun ServerSourceEditDialog(
    source: ConnectionSourceSettings,
    honomiUserName: String?,
    onHonomiAccount: () -> Unit,
    edcbPlayMethod: String,
    canClear: Boolean,
    saving: Boolean,
    onDismiss: () -> Unit,
    onSave: (ConnectionSourceSettings, String) -> Unit,
) {
    val savedHost = source.host.takeUnless { it.endsWith(".honolink.invalid") }.orEmpty()
    var host by remember(source) { mutableStateOf(savedHost) }
    var port by remember(source) { mutableStateOf(source.port) }
    var httpPort by remember(source) { mutableStateOf(source.httpPort.orEmpty()) }
    var playMethod by remember(edcbPlayMethod) { mutableStateOf(edcbPlayMethod) }
    val isEdcb = source.id == ConnectionSource.EDCB.backend
    val isKonomi = source.id == ConnectionSource.KONOMITV.backend
    val hostPlaceholder = when (source.id) {
        ConnectionSource.KONOMITV.backend -> ConnectionSourcePolicy.KONOMI_PLACEHOLDER
        ConnectionSource.EDCB.backend -> "192.168.1.10"
        else -> "http://192.168.1.10"
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(source.label.ifBlank { source.id }) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (isKonomi && ConnectionSourcePolicy.sourceEndpointLabel(source.host, source.port).isNotBlank()) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Icon(Icons.Outlined.AccountCircle, contentDescription = null)
                        Text(
                            honomiUserName ?: stringResource(R.string.profile_service_honomitv),
                            modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis,
                        )
                        TextButton(
                            enabled = !saving && host == savedHost && port == source.port,
                            onClick = onHonomiAccount,
                        ) {
                            Text(stringResource(if (honomiUserName == null) R.string.setting_text_417181d1aebb else R.string.setting_text_33dedd9357ad))
                        }
                    }
                    HorizontalDivider()
                }
                OutlinedTextField(
                    value = host,
                    onValueChange = { host = it },
                    singleLine = true,
                    enabled = !saving,
                    label = { Text(stringResource(R.string.appstrings_settings_item_address)) },
                    placeholder = { Text(hostPlaceholder, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = port,
                    onValueChange = { port = it },
                    singleLine = true,
                    enabled = !saving,
                    label = { Text(stringResource(R.string.appstrings_settings_item_port)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth(),
                )
                if (isKonomi && !saving) {
                    MobileServerDiscovery("HONOMITV") { server ->
                        host = server.address
                        port = server.port.toString()
                    }
                }
                if (isEdcb) {
                    OutlinedTextField(
                        value = httpPort,
                        onValueChange = { httpPort = it },
                        singleLine = true,
                        enabled = !saving,
                        label = { Text(stringResource(R.string.mobile_connection_edcb_http_port)) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    val playOptions = listOf(
                        "DIRECT" to stringResource(R.string.mobile_connection_edcb_play_direct),
                        "API" to stringResource(R.string.mobile_connection_edcb_play_api),
                    )
                    MobileOptionRow(
                        title = stringResource(R.string.mobile_connection_edcb_play_method),
                        current = playOptions.firstOrNull { it.first == playMethod }?.second ?: playOptions.first().second,
                        options = playOptions,
                        enabled = !saving,
                        onSelect = { playMethod = it },
                    )
                }
                if (canClear) {
                    TextButton(
                        enabled = !saving,
                        onClick = {
                            onSave(
                                source.copy(
                                    host = "",
                                    port = port.ifBlank { source.port },
                                    httpPort = if (isEdcb) httpPort.ifBlank { source.httpPort ?: "5510" } else null,
                                ),
                                playMethod,
                            )
                        },
                        colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                    ) {
                        Text(stringResource(R.string.mobile_connection_clear_server))
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = !saving && host.isNotBlank() && port.isNotBlank(),
                onClick = {
                    onSave(
                        source.copy(
                            host = host.trim(),
                            port = port.trim(),
                            httpPort = if (isEdcb) httpPort.trim() else null,
                        ),
                        playMethod,
                    )
                },
            ) {
                Text(stringResource(R.string.components_save))
            }
        },
        dismissButton = {
            TextButton(enabled = !saving, onClick = onDismiss) {
                Text(stringResource(R.string.components_cancel))
            }
        },
    )
}

@Composable
internal fun MobileHeaderProfilesScreen(
    settings: SettingsViewModel,
    profile: UserProfile,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var headerProfiles by remember { mutableStateOf<ConnectionHeaderProfiles?>(null) }
    var editingProfile by remember { mutableStateOf<ConnectionHeaderProfile?>(null) }
    var isNewProfile by remember { mutableStateOf(false) }
    var deletingProfile by remember { mutableStateOf<ConnectionHeaderProfile?>(null) }
    var saving by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(settings) {
        headerProfiles = settings.loadConnectionSettings().headerProfiles
    }

    fun persist(updated: ConnectionHeaderProfiles, onSuccess: () -> Unit = {}) {
        scope.launch {
            saving = true
            error = null
            try {
                headerProfiles = settings.saveHeaderProfiles(updated)
                Toast.makeText(context, context.getString(R.string.mobile_header_saved), Toast.LENGTH_SHORT).show()
                onSuccess()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (e: IllegalArgumentException) {
                error = e.message
            } finally {
                saving = false
            }
        }
    }

    if (!profile.isOwner) {
        Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
            Text(
                stringResource(R.string.profile_backend_shared_edit_owner_only),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        return
    }

    val current = headerProfiles
    if (current == null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
        return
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
            // Overview card explaining Header Profiles
            MobileGroupedCard {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.VpnKey,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(22.dp),
                        )
                        Text(
                            stringResource(R.string.mobile_header_profiles_title),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                    Text(
                        stringResource(R.string.mobile_header_profiles_desc),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        stringResource(R.string.mobile_header_profiles_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            error?.let { err ->
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.errorContainer,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        err,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    )
                }
            }

            // Section 1: Profiles List
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                MobileSectionLabel(stringResource(R.string.mobile_header_profiles_section_list))
                MobileGroupedCard {
                    if (current.profiles.isEmpty()) {
                        Text(
                            stringResource(R.string.mobile_header_profiles_empty),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 16.dp),
                        )
                    } else {
                        current.profiles.forEachIndexed { index, item ->
                            if (index > 0) MobileCardDivider()
                            val headerNames = item.headers.joinToString(", ") { it.name }
                            val countText = stringResource(R.string.mobile_header_profile_headers_count, item.headers.size)
                            val supporting = if (headerNames.isNotBlank()) "$countText · $headerNames" else countText
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable(enabled = !saving) {
                                        isNewProfile = false
                                        editingProfile = item
                                    }
                                    .heightIn(min = 58.dp)
                                    .padding(start = 16.dp, end = 6.dp, top = 10.dp, bottom = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Icon(
                                    Icons.Outlined.VpnKey,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(22.dp),
                                )
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(
                                        item.name,
                                        style = MaterialTheme.typography.bodyLarge,
                                        fontWeight = FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        supporting,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                IconButton(
                                    enabled = !saving,
                                    onClick = { deletingProfile = item },
                                ) {
                                    Icon(
                                        Icons.Outlined.DeleteOutline,
                                        contentDescription = stringResource(R.string.components_delete),
                                        tint = MaterialTheme.colorScheme.error,
                                    )
                                }
                            }
                        }
                    }
                }
                FilledTonalButton(
                    enabled = !saving,
                    onClick = {
                        isNewProfile = true
                        editingProfile = ConnectionHeaderProfile(
                            id = UUID.randomUUID().toString(),
                            name = "",
                            headers = emptyList(),
                        )
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.mobile_header_profiles_add))
                }
            }

            // Section 2: Backend Assignments
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                MobileSectionLabel(stringResource(R.string.mobile_header_profiles_section_assign))
                MobileGroupedCard {
                    val noneLabel = stringResource(R.string.mobile_header_assign_none)
                    val options = remember(current.profiles, noneLabel) {
                        listOf("" to noneLabel) + current.profiles.map { it.id to it.name }
                    }
                    HEADER_PROFILE_BACKEND_OPTIONS.forEachIndexed { index, (backendId, backendLabel) ->
                        if (index > 0) MobileCardDivider()
                        val assignedId = current.assignments[backendId].orEmpty()
                        val assignedLabel = options.firstOrNull { it.first == assignedId }?.second ?: noneLabel
                        MobileOptionRow(
                            title = backendLabel,
                            current = assignedLabel,
                            options = options,
                            enabled = !saving,
                            onSelect = { selectedId ->
                                val nextAssignments = current.assignments.toMutableMap()
                                if (selectedId.isBlank()) {
                                    nextAssignments.remove(backendId)
                                } else {
                                    nextAssignments[backendId] = selectedId
                                }
                                if (nextAssignments != current.assignments) {
                                    persist(current.copy(assignments = nextAssignments))
                                }
                            },
                        )
                    }
                }
            }
        }
        if (saving) {
            LinearProgressIndicator(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .height(2.dp),
            )
        }
    }

    editingProfile?.let { target ->
        HeaderProfileEditorDialog(
            initial = target,
            isNew = isNewProfile,
            saving = saving,
            onDismiss = { if (!saving) editingProfile = null },
            onSave = { updated ->
                val nextProfiles = if (isNewProfile) {
                    current.profiles + updated
                } else {
                    current.profiles.map { if (it.id == updated.id) updated else it }
                }
                persist(current.copy(profiles = nextProfiles)) {
                    editingProfile = null
                }
            },
        )
    }

    deletingProfile?.let { target ->
        AlertDialog(
            onDismissRequest = { if (!saving) deletingProfile = null },
            title = { Text(target.name) },
            text = { Text(stringResource(R.string.mobile_header_delete_confirm, target.name)) },
            confirmButton = {
                TextButton(
                    enabled = !saving,
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                    onClick = {
                        val nextProfiles = current.profiles.filterNot { it.id == target.id }
                        val nextAssignments = current.assignments.filterValues { it != target.id }
                        persist(current.copy(profiles = nextProfiles, assignments = nextAssignments)) {
                            deletingProfile = null
                        }
                    },
                ) {
                    Text(stringResource(R.string.components_delete))
                }
            },
            dismissButton = {
                TextButton(enabled = !saving, onClick = { deletingProfile = null }) {
                    Text(stringResource(R.string.components_cancel))
                }
            },
        )
    }
}

private data class EditableHeaderRow(
    val key: String = UUID.randomUUID().toString(),
    val name: String = "",
    val value: String = "",
    val valueConfigured: Boolean = false,
    val visible: Boolean = false,
)

@Composable
private fun HeaderProfileEditorDialog(
    initial: ConnectionHeaderProfile,
    isNew: Boolean,
    saving: Boolean,
    onDismiss: () -> Unit,
    onSave: (ConnectionHeaderProfile) -> Unit,
) {
    var name by remember(initial) { mutableStateOf(initial.name) }
    var rows by remember(initial) {
        mutableStateOf(
            initial.headers.map {
                EditableHeaderRow(
                    name = it.name,
                    value = it.value.orEmpty(),
                    valueConfigured = it.valueConfigured,
                )
            }
        )
    }

    val normalizedNames = rows.map { it.name.trim().lowercase() }
    val hasDuplicateName = normalizedNames.size != normalizedNames.toSet().size
    val allHeadersValid = rows.all { row ->
        row.name.trim().isNotEmpty() && (row.value.isNotEmpty() || row.valueConfigured)
    }
    val canSave = !saving && name.isNotBlank() && allHeadersValid && !hasDuplicateName

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                stringResource(
                    if (isNew) R.string.mobile_header_profiles_add else R.string.mobile_header_profile_edit,
                ),
            )
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    singleLine = true,
                    enabled = !saving,
                    label = { Text(stringResource(R.string.mobile_header_profile_name)) },
                    placeholder = { Text(stringResource(R.string.mobile_header_profile_name_hint)) },
                    modifier = Modifier.fillMaxWidth(),
                )

                rows.forEachIndexed { index, row ->
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                OutlinedTextField(
                                    value = row.name,
                                    onValueChange = { updated ->
                                        rows = rows.mapIndexed { i, item ->
                                            if (i == index) item.copy(name = updated) else item
                                        }
                                    },
                                    singleLine = true,
                                    enabled = !saving,
                                    label = { Text(stringResource(R.string.mobile_header_name)) },
                                    placeholder = { Text("CF-Access-Client-Id") },
                                    modifier = Modifier.weight(1f),
                                )
                                IconButton(
                                    enabled = !saving,
                                    onClick = { rows = rows.filterIndexed { i, _ -> i != index } },
                                ) {
                                    Icon(
                                        Icons.Outlined.Close,
                                        contentDescription = stringResource(R.string.components_delete),
                                    )
                                }
                            }
                            OutlinedTextField(
                                value = row.value,
                                onValueChange = { updated ->
                                    rows = rows.mapIndexed { i, item ->
                                        if (i == index) item.copy(value = updated) else item
                                    }
                                },
                                singleLine = true,
                                enabled = !saving,
                                label = { Text(stringResource(R.string.mobile_header_value)) },
                                placeholder = {
                                    if (row.valueConfigured && row.value.isEmpty()) {
                                        Text(stringResource(R.string.mobile_header_value_configured))
                                    }
                                },
                                visualTransformation = if (row.visible) VisualTransformation.None else PasswordVisualTransformation(),
                                trailingIcon = {
                                    IconButton(
                                        onClick = {
                                            rows = rows.mapIndexed { i, item ->
                                                if (i == index) item.copy(visible = !item.visible) else item
                                            }
                                        },
                                    ) {
                                        Icon(
                                            if (row.visible) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                                            contentDescription = null,
                                        )
                                    }
                                },
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }

                if (hasDuplicateName) {
                    Text(
                        stringResource(R.string.settings_header_duplicate_name),
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        enabled = !saving,
                        onClick = { rows = rows + EditableHeaderRow() },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.mobile_header_add))
                    }
                    OutlinedButton(
                        enabled = !saving,
                        onClick = {
                            val existing = rows.map { it.name.trim().lowercase() }.toSet()
                            val toAdd = listOf("CF-Access-Client-Id", "CF-Access-Client-Secret")
                                .filter { it.lowercase() !in existing }
                                .map { EditableHeaderRow(name = it) }
                            if (toAdd.isNotEmpty()) {
                                rows = rows + toAdd
                                if (name.isBlank()) name = "Cloudflare Access"
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Icon(Icons.Outlined.Shield, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.mobile_header_add_cf))
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = canSave,
                onClick = {
                    onSave(
                        ConnectionHeaderProfile(
                            id = initial.id,
                            name = name.trim(),
                            headers = rows.map { row ->
                                ConnectionHeader(
                                    name = row.name.trim(),
                                    value = row.value.takeIf { it.isNotEmpty() },
                                    valueConfigured = row.valueConfigured || row.value.isNotEmpty(),
                                )
                            },
                        )
                    )
                },
            ) {
                Text(stringResource(R.string.components_save))
            }
        },
        dismissButton = {
            TextButton(enabled = !saving, onClick = onDismiss) {
                Text(stringResource(R.string.components_cancel))
            }
        },
    )
}

@Composable
internal fun MobileServerDiscovery(type: String, onSelect: (DiscoveredServer) -> Unit) {
    val network by rememberNetworkConnectionStatus()
    if (!network.isAvailable || (network.transport != NetworkTransport.WIFI && network.transport != NetworkTransport.ETHERNET)) {
        TextButton(enabled = false, onClick = {}) { Text(stringResource(R.string.setting_text_ce86cb5673ac)) }
        return
    }
    var scan by remember { mutableIntStateOf(0) }
    var results by remember(type, scan) { mutableStateOf<List<DiscoveredServer>?>(null) }
    var error by remember(type, scan) { mutableStateOf<String?>(null) }
    val context = LocalContext.current
    LaunchedEffect(type, scan) {
        try {
            results = discoverServers(type)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (e: Exception) {
            error = context.getString(R.string.setting_text_0013c3f404a7, e.message)
        }
    }
    if (results == null && error == null) {
        LinearProgressIndicator(Modifier.fillMaxWidth())
        Text(stringResource(R.string.setting_text_58df6e89ae8c), style = MaterialTheme.typography.bodySmall)
    } else {
        error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
        if (results?.isEmpty() == true) {
            Text(
                stringResource(R.string.setting_text_6dc0035c7f90),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        results.orEmpty().forEach { server ->
            ListItem(
                headlineContent = { Text(server.name) },
                supportingContent = { Text(if (server.port > 0) server.address + ":" + server.port else server.address) },
                modifier = Modifier.clickable { onSelect(server) },
            )
        }
        TextButton(onClick = { scan++ }) { Text(stringResource(R.string.setting_text_ce86cb5673ac)) }
    }
}

@Composable
internal fun MobileHonoLinkSettingsScreen(
    settings: SettingsViewModel,
    profile: UserProfile,
    onConfigureServer: () -> Unit,
) {
    val hasLink by HonoLinkPlugin.installed.collectAsStateWithLifecycle()
    val honomi by settings.honomiSession.collectAsStateWithLifecycle()
    val konomiState by settings.honoLinkState.collectAsStateWithLifecycle()
    val jellyfin by settings.jellyfinSettings.collectAsStateWithLifecycle()
    val jellyfinClient = settings.jellyfinHonoLink
    val jellyfinState by (jellyfinClient?.state ?: remember { kotlinx.coroutines.flow.MutableStateFlow<LinkState>(LinkState.Idle) }).collectAsStateWithLifecycle()
    val address by settings.konomiIp.collectAsStateWithLifecycle()
    val hasLocalKonomi = address.isNotBlank() &&
        address != ConnectionSourcePolicy.KONOMI_PLACEHOLDER &&
        !address.endsWith(".honolink.invalid")
    val konomiPaired = honomi?.honoLink != null
    val jellyfinPaired = jellyfin.isConfigured && jellyfin.url.endsWith(".jellyfin.honolink.invalid:8096")

    var openKonomiDialog by remember { mutableStateOf(false) }
    var openJellyfinDialog by remember { mutableStateOf(false) }
    var openPairing by remember { mutableStateOf(false) }

    if (profile.isGuest) {
        Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
            Text(
                stringResource(R.string.profile_backend_shared_edit_owner_only),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        return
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
            // Overview card with HonoLink introduction
            MobileGroupedCard {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(
                            imageVector = ImageVector.vectorResource(R.drawable.ic_honolink_logo),
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(24.dp),
                        )
                        Text(
                            stringResource(R.string.mobile_honolink_title),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                    Text(
                        stringResource(R.string.honolink_summary),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        stringResource(R.string.honolink_upgrade_description),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            // Section 1: Plugin status
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                MobileSectionLabel(stringResource(R.string.mobile_honolink_section_plugin))
                MobileGroupedCard {
                    val recovery = konomiState.recoveryActionRes() ?: jellyfinState.recoveryActionRes()
                    MobileGroupedNavRow(
                        icon = ImageVector.vectorResource(R.drawable.ic_honolink_logo),
                        label = stringResource(R.string.mobile_honolink_title),
                        supporting = when {
                            !hasLink -> stringResource(R.string.honolink_plugin_not_installed)
                            recovery != null -> stringResource(recovery)
                            else -> stringResource(R.string.mobile_honolink_plugin_installed)
                        },
                        iconHighlight = hasLink && recovery == null,
                        onClick = { openKonomiDialog = true },
                    )
                }
            }

            // Section 2: Supported Backends (KonomiTV & Jellyfin)
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                MobileSectionLabel(stringResource(R.string.mobile_honolink_section_backends))
                MobileGroupedCard {
                    val konomiRecovery = konomiState.recoveryActionRes()
                    val konomiSupporting = when {
                        !hasLink -> stringResource(R.string.honolink_plugin_not_installed)
                        konomiRecovery != null -> stringResource(konomiRecovery)
                        konomiState == LinkState.Connected -> stringResource(R.string.honolink_status_connected)
                        konomiPaired -> listOfNotNull(
                            honomi?.userName?.takeIf { it.isNotBlank() },
                            stringResource(R.string.honolink_status_paired),
                        ).joinToString(" · ")
                        hasLocalKonomi -> stringResource(R.string.honolink_upgrade)
                        else -> stringResource(R.string.appstrings_settings_value_unset)
                    }
                    MobileGroupedNavRow(
                        icon = mobileServerIcon(ConnectionSource.KONOMITV.backend),
                        label = stringResource(R.string.profile_service_honomitv),
                        supporting = konomiSupporting,
                        iconHighlight = hasLink && konomiRecovery == null && (konomiState == LinkState.Connected || konomiPaired),
                        onClick = { openKonomiDialog = true },
                    )
                    MobileCardDivider()
                    val jellyfinRecovery = jellyfinState.recoveryActionRes()
                    val jellyfinSupporting = when {
                        !hasLink -> stringResource(R.string.honolink_plugin_not_installed)
                        jellyfinRecovery != null -> stringResource(jellyfinRecovery)
                        jellyfinState == LinkState.Connected -> stringResource(R.string.honolink_status_connected)
                        jellyfinPaired -> listOfNotNull(
                            jellyfin.username.takeIf { it.isNotBlank() },
                            stringResource(R.string.honolink_status_paired),
                        ).joinToString(" · ")
                        jellyfin.isConfigured -> jellyfin.username + " · " + ConnectionSourcePolicy.jellyfinHostLabel(jellyfin.url)
                        else -> stringResource(R.string.appstrings_settings_value_unset)
                    }
                    MobileGroupedNavRow(
                        icon = mobileServerIcon(HeaderProfileBackends.JELLYFIN),
                        label = stringResource(R.string.profile_service_jellyfin),
                        supporting = jellyfinSupporting,
                        iconHighlight = hasLink && jellyfinRecovery == null && (jellyfinState == LinkState.Connected || jellyfinPaired),
                        onClick = { openJellyfinDialog = true },
                    )
                }
            }

            Text(
                stringResource(R.string.honolink_disclaimer),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 4.dp),
            )
        }
    }

    if (openKonomiDialog) {
        moe.huggy.honorebi.ui.setting.HonoLinkDialog(
            settings = settings,
            tv = false,
            dismiss = { openKonomiDialog = false },
            localSignIn = {
                openKonomiDialog = false
                if (hasLocalKonomi) openPairing = true else onConfigureServer()
            },
            compactIntro = true,
        )
    }
    if (openJellyfinDialog) {
        moe.huggy.honorebi.ui.setting.JellyfinHonoLinkDialog(
            settings = settings,
            tv = false,
            dismiss = { openJellyfinDialog = false },
            compactIntro = true,
        )
    }
    if (openPairing) HonomiPairing(settings) { openPairing = false }
}

@Composable
internal fun MobileAccountRows(
    settings: SettingsViewModel,
    profile: UserProfile,
    onConfigureServer: () -> Unit,
    onOpenHonoLink: () -> Unit = {},
) {
    val honomi by settings.honomiSession.collectAsStateWithLifecycle()
    val hasLink by HonoLinkPlugin.installed.collectAsStateWithLifecycle()
    val honoLinkState by settings.honoLinkState.collectAsStateWithLifecycle()
    val address by settings.konomiIp.collectAsStateWithLifecycle()
    val jellyfin by settings.jellyfinSettings.collectAsStateWithLifecycle()
    val hasHonomi = address.isNotBlank() && address != ConnectionSourcePolicy.KONOMI_PLACEHOLDER &&
        (hasLink || !address.endsWith(".honolink.invalid"))
    var pairing by remember { mutableStateOf(false) }
    var jellyfinOpen by remember { mutableStateOf(false) }
    var showLink by remember { mutableStateOf(false) }
    var logout by remember { mutableStateOf(false) }

    MobileGroupedNavRow(
        icon = Icons.Outlined.AccountCircle,
        label = stringResource(R.string.profile_service_honomitv),
        supporting = honomi?.userName ?: stringResource(
            if (hasHonomi) R.string.setting_text_927fa2b923b8 else R.string.appstrings_settings_value_unset,
        ),
        enabled = hasHonomi || profile.isOwner,
        onClick = {
            when {
                honomi != null -> logout = true
                hasHonomi && hasLink -> showLink = true
                hasHonomi -> pairing = true
                else -> onConfigureServer()
            }
        },
    )
    MobileCardDivider()
    if (!profile.isGuest) {
        val recovery = honoLinkState.recoveryActionRes()
        val jellyfinPaired = jellyfin.isConfigured && jellyfin.url.endsWith(".jellyfin.honolink.invalid:8096")
        val pairedCount = (if (honomi?.honoLink != null) 1 else 0) + (if (jellyfinPaired) 1 else 0)
        val honoLinkSupporting = when {
            !hasLink -> stringResource(R.string.honolink_plugin_not_installed)
            recovery != null -> stringResource(recovery)
            honoLinkState == LinkState.Connected -> stringResource(R.string.honolink_status_connected)
            pairedCount > 0 -> stringResource(R.string.mobile_honolink_paired_count, pairedCount)
            hasHonomi -> stringResource(R.string.honolink_upgrade)
            else -> stringResource(R.string.honolink_remote)
        }
        MobileGroupedNavRow(
            icon = ImageVector.vectorResource(R.drawable.ic_honolink_logo),
            label = stringResource(R.string.mobile_honolink_title),
            supporting = honoLinkSupporting,
            onClick = onOpenHonoLink,
        )
        MobileCardDivider()
    }
    MobileGroupedNavRow(
        icon = mobileServerIcon(HeaderProfileBackends.JELLYFIN),
        label = stringResource(R.string.profile_service_jellyfin),
        supporting = if (jellyfin.isConfigured) {
            jellyfin.username + " · " + ConnectionSourcePolicy.jellyfinHostLabel(jellyfin.url)
        } else {
            stringResource(R.string.setting_text_f92e5c91ca76)
        },
        onClick = { jellyfinOpen = true },
    )

    if (pairing) HonomiPairing(settings) { pairing = false }
    if (jellyfinOpen) JellyfinSignIn(settings, profile.isOwner || !profile.jellyfinAccount.useSharedServer) { jellyfinOpen = false }
    if (logout) MobileHonomiLogout(settings) { logout = false }
}

@Composable
internal fun HonomiPairing(settings: SettingsViewModel, dismiss: () -> Unit) {
    var request by remember { mutableStateOf<DeviceAuthRequest?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var attempt by remember { mutableIntStateOf(0) }
    val context = LocalContext.current
    LaunchedEffect(attempt) {
        error = null
        request = null
        val pairing = settings.createHonomiPairing().getOrElse {
            error = it.message ?: context.getString(R.string.setting_text_2b0acc0fe74d)
            return@LaunchedEffect
        }
        request = pairing
        openInAppBrowser(context, pairing.verificationUrl)
        val completed = withTimeoutOrNull(pairing.expiresIn * 1000L) {
            while (true) {
                delay(pairing.interval * 1000L)
                val session = settings.pollHonomiPairing(pairing).getOrElse {
                    error = it.message ?: context.getString(R.string.setting_text_9f58eb72cb23)
                    return@withTimeoutOrNull false
                }
                if (session != null) break
            }
            true
        }
        if (completed == true) dismiss()
        else if (completed == null) error = context.getString(R.string.setting_text_a1a46e8309f3)
    }
    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text(stringResource(R.string.setting_text_927fa2b923b8)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                val pairing = request
                when {
                    error != null -> Text(error.orEmpty(), color = MaterialTheme.colorScheme.error)
                    pairing == null -> LinearProgressIndicator()
                    else -> SelectionContainer {
                        Column {
                            Text(pairing.userCode.chunked(4).joinToString(" "), style = MaterialTheme.typography.headlineMedium)
                            Text(pairing.verificationUrl)
                        }
                    }
                }
            }
        },
        confirmButton = {
            if (error != null) TextButton(onClick = { attempt++ }) { Text(stringResource(R.string.home_retry)) }
            else request?.let { pairing ->
                TextButton(onClick = { openInAppBrowser(context, pairing.verificationUrl) }) {
                    Text(stringResource(R.string.mobile_authorize))
                }
            }
        },
        dismissButton = { TextButton(onClick = dismiss) { Text(stringResource(R.string.components_cancel)) } },
    )
}

private enum class SignInMethod { PASSWORD, QUICK_CONNECT }

@Composable
internal fun JellyfinSignIn(settings: SettingsViewModel, canEditUrl: Boolean, dismiss: () -> Unit) {
    val hasLink by HonoLinkPlugin.installed.collectAsStateWithLifecycle()
    val saved by settings.jellyfinSettings.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var url by remember {
        mutableStateOf(saved.url.takeUnless { !hasLink && it.endsWith(".jellyfin.honolink.invalid:8096") }.orEmpty())
    }
    var user by remember { mutableStateOf(saved.username) }
    var password by remember { mutableStateOf("") }
    var remote by remember { mutableStateOf(false) }
    if (remote) {
        moe.huggy.honorebi.ui.setting.JellyfinHonoLinkDialog(settings, false, dismiss)
        return
    }
    var method by remember { mutableStateOf<SignInMethod?>(null) }
    var code by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    val normalized = ConnectionSourcePolicy.normalizeJellyfinUrl(url)
    LaunchedEffect(method) {
        val action = method ?: return@LaunchedEffect
        error = null
        code = null
        try {
            when (action) {
                SignInMethod.PASSWORD -> settings.connectJellyfin(normalized, user.trim(), password).getOrThrow()
                SignInMethod.QUICK_CONNECT -> {
                    val session = settings.startJellyfinQuickConnect(normalized)
                    code = session.code
                    val authenticated = withTimeoutOrNull(600_000L) {
                        do { delay(5000) } while (!settings.pollJellyfinQuickConnect(session))
                        true
                    }
                    if (authenticated == null) {
                        error = context.getString(R.string.setting_text_17ccb5de9ba6)
                        method = null
                        return@LaunchedEffect
                    }
                }
            }
            dismiss()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            error = failure.message ?: context.getString(R.string.settings_jellyfin_connect_error)
            method = null
        }
    }
    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text(stringResource(R.string.setting_text_f92e5c91ca76)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (method != null) {
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                    code?.let { SelectionContainer { Text(stringResource(R.string.setting_jellyfin_quick_code, it)) } }
                } else {
                    if ((canEditUrl && !saved.isConfigured) || saved.url.endsWith(".jellyfin.honolink.invalid:8096")) {
                        Button(onClick = { remote = true }) { Text("HonoLink · Quick Connect") }
                    }
                    OutlinedTextField(
                        url, { url = it }, readOnly = !canEditUrl, singleLine = true,
                        label = { Text(stringResource(R.string.setting_text_9b5458c5d63d)) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    if (!canEditUrl) Text(stringResource(R.string.profile_backend_shared_edit_owner_only))
                    Button(enabled = normalized.isNotBlank(), onClick = { method = SignInMethod.QUICK_CONNECT }) {
                        Text(stringResource(R.string.setting_text_3344ddaead10))
                    }
                    OutlinedTextField(
                        user, { user = it }, singleLine = true,
                        label = { Text(stringResource(R.string.setting_text_7d25d9bcaa8b)) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        password, { password = it }, singleLine = true,
                        label = { Text(stringResource(R.string.setting_text_a9694dc2e83b)) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        visualTransformation = PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                    if (canEditUrl) MobileServerDiscovery("JELLYFIN") { url = it.address }
                    if (saved.isConfigured) TextButton(onClick = { settings.disconnectJellyfin(); dismiss() }) {
                        Text(stringResource(R.string.setting_text_092575584aa9))
                    }
                }
            }
        },
        confirmButton = {
            if (method == null) TextButton(
                enabled = normalized.isNotBlank() && user.isNotBlank(),
                onClick = { method = SignInMethod.PASSWORD },
            ) { Text(stringResource(R.string.setting_text_af988131e745)) }
        },
        dismissButton = { TextButton(onClick = dismiss) { Text(stringResource(R.string.components_cancel)) } },
    )
}
