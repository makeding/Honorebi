package moe.huggy.honorebi.ui.mobile

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.Dvr
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.beeregg2001.komorebi.R
import com.beeregg2001.komorebi.data.ConnectionSettingsSnapshot
import com.beeregg2001.komorebi.data.ConnectionSource
import com.beeregg2001.komorebi.data.ConnectionSourcePolicy
import com.beeregg2001.komorebi.data.ConnectionSourceSettings
import com.beeregg2001.komorebi.data.profile.UserProfile
import com.beeregg2001.komorebi.ui.components.HonorebiMark
import com.beeregg2001.komorebi.viewmodel.SettingsViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import moe.huggy.honorebi.data.honolink.LinkState

@Composable
internal fun MobileInitialSetupScreen(
    settings: SettingsViewModel,
    profile: UserProfile,
    canFinish: Boolean,
    onFinish: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val accessConfig by settings.cloudflareAccessConfiguration.collectAsStateWithLifecycle()
    val jellyfin by settings.jellyfinSettings.collectAsStateWithLifecycle()
    val honomi by settings.honomiSession.collectAsStateWithLifecycle()
    val honoLinkState by settings.honoLink.state.collectAsStateWithLifecycle()
    var snapshot by remember { mutableStateOf<ConnectionSettingsSnapshot?>(null) }
    var editingSource by remember { mutableStateOf<ConnectionSourceSettings?>(null) }
    var jellyfinOpen by remember { mutableStateOf(false) }
    var pairingOpen by remember { mutableStateOf(false) }
    var showLink by remember { mutableStateOf(false) }
    var showHeaderProfiles by rememberSaveable { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(settings, jellyfin, honomi, showHeaderProfiles) {
        snapshot = settings.loadConnectionSettings()
    }

    if (showHeaderProfiles) {
        BackHandler { showHeaderProfiles = false }
        Column(
            Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 52.dp)
                    .padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = { showHeaderProfiles = false }) {
                    Icon(Icons.AutoMirrored.Outlined.ArrowBack, stringResource(R.string.mobile_back))
                }
                Text(
                    stringResource(R.string.mobile_header_profiles_title),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f).padding(start = 4.dp),
                )
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f))
            Box(Modifier.weight(1f).fillMaxWidth()) {
                MobileHeaderProfilesScreen(settings = settings, profile = profile)
            }
        }
        return
    }

    val current = snapshot
    if (current == null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
        return
    }

    fun persist(transform: (ConnectionSettingsSnapshot) -> ConnectionSettingsSnapshot, onSuccess: () -> Unit = {}) {
        scope.launch {
            saving = true
            error = null
            try {
                // Reload before applying edits so concurrent Jellyfin/header changes are preserved.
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

    Column(
        Modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)),
    ) {
        Box(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentAlignment = Alignment.TopCenter,
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 680.dp)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 20.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp),
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    HonorebiMark(Modifier.size(56.dp))
                    Text(
                        stringResource(R.string.components_initial_connection),
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center,
                    )
                    Text(
                        stringResource(R.string.mobile_initial_setup_subtitle),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                }

                if (saving) {
                    LinearProgressIndicator(Modifier.fillMaxWidth())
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

                // Section 1: TV Backends (KonomiTV, EDCB, EPGStation, Mirakurun)
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    MobileSectionLabel(stringResource(R.string.mobile_initial_setup_tv_backends))
                    MobileGroupedCard {
                        current.sources.forEachIndexed { index, source ->
                            if (index > 0) MobileCardDivider()
                            val endpoint = ConnectionSourcePolicy.sourceEndpointLabel(source.host, source.port)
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
                                    imageVector = when (source.id) {
                                        ConnectionSource.KONOMITV.backend -> Icons.Outlined.LiveTv
                                        ConnectionSource.EDCB.backend -> Icons.AutoMirrored.Outlined.Dvr
                                        ConnectionSource.EPGSTATION.backend -> Icons.Outlined.Storage
                                        else -> Icons.Outlined.Sensors
                                    },
                                    contentDescription = null,
                                    tint = if (isConfigured) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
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
                                if (isConfigured) {
                                    Icon(
                                        Icons.Outlined.CheckCircle,
                                        contentDescription = null,
                                        modifier = Modifier.size(20.dp),
                                        tint = MaterialTheme.colorScheme.primary,
                                    )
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

                        val konomiHost = current.sources.firstOrNull { it.id == ConnectionSource.KONOMITV.backend }?.host.orEmpty()
                        val hasLocalKonomi = ConnectionSource.KONOMITV in configured && !konomiHost.endsWith(".honolink.invalid")
                        if (hasLocalKonomi) {
                            MobileCardDivider()
                            MobileGroupedNavRow(
                                icon = Icons.Outlined.AccountCircle,
                                label = stringResource(R.string.profile_service_honomitv),
                                supporting = honomi?.userName ?: stringResource(R.string.mobile_initial_setup_account_optional),
                                iconHighlight = honomi != null,
                                enabled = !saving,
                                trailing = if (honomi != null) {
                                    {
                                        Icon(
                                            Icons.Outlined.CheckCircle,
                                            contentDescription = null,
                                            modifier = Modifier.size(20.dp),
                                            tint = MaterialTheme.colorScheme.primary,
                                        )
                                    }
                                } else null,
                                onClick = { if (honomi == null) showLink = true },
                            )
                        }
                    }
                }

                // Main System selector when multiple TV backends are configured
                if (configured.size > 1) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        MobileSectionLabel(stringResource(R.string.mobile_connection_main_system))
                        MobileGroupedCard {
                            configured.forEachIndexed { index, source ->
                                if (index > 0) MobileCardDivider()
                                val selected = current.mainSystem == source.backend
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable(enabled = !saving && !selected) {
                                            persist({ it.copy(mainSystem = source.backend) })
                                        }
                                        .heightIn(min = 50.dp)
                                        .padding(horizontal = 12.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    RadioButton(
                                        selected = selected,
                                        enabled = !saving,
                                        onClick = { if (!selected) persist({ it.copy(mainSystem = source.backend) }) },
                                    )
                                    Text(
                                        source.label,
                                        style = MaterialTheme.typography.bodyLarge,
                                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                    )
                                }
                            }
                        }
                    }
                }

                // Section 2: Media Library (Jellyfin)
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    MobileSectionLabel(stringResource(R.string.mobile_initial_setup_media_library))
                    MobileGroupedCard {
                        MobileGroupedNavRow(
                            icon = Icons.Outlined.VideoLibrary,
                            label = stringResource(R.string.profile_service_jellyfin),
                            supporting = if (jellyfin.isConfigured) {
                                jellyfin.username + " · " + ConnectionSourcePolicy.jellyfinHostLabel(jellyfin.url)
                            } else {
                                stringResource(R.string.appstrings_settings_value_unset)
                            },
                            iconHighlight = jellyfin.isConfigured,
                            enabled = !saving,
                            trailing = if (jellyfin.isConfigured) {
                                {
                                    Icon(
                                        Icons.Outlined.CheckCircle,
                                        contentDescription = null,
                                        modifier = Modifier.size(20.dp),
                                        tint = MaterialTheme.colorScheme.primary,
                                    )
                                }
                            } else null,
                            onClick = { jellyfinOpen = true },
                        )
                    }
                }

                // Section 3: Access & Security (Cloudflare Access headers & self-signed certs)
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    MobileSectionLabel(stringResource(R.string.mobile_initial_setup_access_security))
                    MobileGroupedCard {
                        MobileGroupedNavRow(
                            icon = Icons.Outlined.VpnKey,
                            label = stringResource(R.string.mobile_header_profiles_title),
                            supporting = headerSummary,
                            enabled = !saving,
                            onClick = { showHeaderProfiles = true },
                        )
                        MobileCardDivider()
                        val honoLinkDone = honoLinkState == LinkState.Connected || honomi?.honoLink != null
                        MobileGroupedNavRow(
                            icon = Icons.Outlined.Link,
                            label = "HonoLink",
                            supporting = when {
                                honoLinkState == LinkState.Connected -> listOfNotNull(
                                    honomi?.userName?.takeIf { it.isNotBlank() },
                                    stringResource(R.string.honolink_status_connected),
                                ).joinToString(" · ")
                                honomi?.honoLink != null -> listOfNotNull(
                                    honomi?.userName?.takeIf { it.isNotBlank() },
                                    stringResource(R.string.honolink_status_paired),
                                ).joinToString(" · ")
                                else -> stringResource(R.string.honolink_summary)
                            },
                            iconHighlight = honoLinkDone,
                            enabled = !saving,
                            trailing = if (honoLinkDone) {
                                {
                                    Icon(
                                        Icons.Outlined.CheckCircle,
                                        contentDescription = null,
                                        modifier = Modifier.size(20.dp),
                                        tint = MaterialTheme.colorScheme.primary,
                                    )
                                }
                            } else null,
                            onClick = { showLink = true },
                        )
                        MobileCardDivider()
                        MobileSwitchRow(
                            title = stringResource(R.string.mobile_connection_trust_self_signed),
                            supporting = stringResource(R.string.mobile_connection_trust_self_signed_desc),
                            checked = current.trustLocalSelfSignedCerts,
                            enabled = !saving,
                            onCheckedChange = { enabled ->
                                scope.launch {
                                    saving = true
                                    try {
                                        settings.actions.setTrustLocalSelfSignedCerts(enabled)
                                        snapshot = current.copy(trustLocalSelfSignedCerts = enabled)
                                    } finally {
                                        saving = false
                                    }
                                }
                            },
                        )
                    }
                }
            }
        }

        // Sticky bottom action bar
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainer,
            tonalElevation = 2.dp,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom)),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f))
                Column(
                    modifier = Modifier
                        .widthIn(max = 680.dp)
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (!canFinish) {
                        Text(
                            stringResource(R.string.mobile_initial_setup_hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )
                    }
                    Button(
                        onClick = onFinish,
                        enabled = canFinish && !saving,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    ) {
                        Text(stringResource(R.string.mobile_initial_setup_start))
                    }
                }
            }
        }
    }

    editingSource?.let { source ->
        val canClear = configured.any { it.backend != source.id } || jellyfin.isConfigured
        ServerSourceEditDialog(
            source = source,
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

    if (jellyfinOpen) {
        JellyfinSignIn(settings = settings, canEditUrl = true) {
            jellyfinOpen = false
        }
    }

    if (showLink) {
        moe.huggy.honorebi.ui.setting.HonoLinkDialog(
            settings = settings,
            tv = false,
            dismiss = { showLink = false },
            localSignIn = {
                showLink = false
                val source = current.sources.first { it.id == ConnectionSource.KONOMITV.backend }
                if (ConnectionSource.KONOMITV in configured && !source.host.endsWith(".honolink.invalid")) {
                    pairingOpen = true
                } else {
                    editingSource = source
                }
            },
        )
    }

    if (pairingOpen) {
        HonomiPairing(settings = settings) {
            pairingOpen = false
        }
    }
}
